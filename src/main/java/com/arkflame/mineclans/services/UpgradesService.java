package com.arkflame.mineclans.services;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.utils.MaterialFallbacks;
import com.arkflame.mineclans.api.events.BankTransactionEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.services.DisbandTombstones;
import com.arkflame.mineclans.api.events.UpgradeEvent;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.UpgradeItemRequirement.Facts;

import net.milkbowl.vault.economy.Economy;

public class UpgradesService implements Listener {
    public static final String PERMISSION = "mineclans.upgrades";
    private final MineClans plugin;
    private volatile boolean enabled;
    private volatile int baseMembers;
    private volatile Map<UpgradeType, List<Tier>> tiers = new EnumMap<>(UpgradeType.class);
    private volatile PaymentSource paymentSource = PaymentSource.PLAYER;
    private final UpgradeRefundQueue refunds;
    private final Function<Player, Wallet> wallets;

    public UpgradesService(MineClans plugin) {
        this.plugin = plugin;
        this.refunds = new UpgradeRefundQueue(refundStore());
        wallets = plugin.getServer().getPluginManager().isPluginEnabled("Vault") ? vaultWallets(plugin) : player -> null;
        reload();
    }

    /**
     * Re-reads upgrades.yml and rebuilds every tier. Invalid levels are logged
     * and skipped, keeping the levels that parsed before the bad entry.
     */
    public synchronized void reload() {
        File file = new File(plugin.getDataFolder(), "upgrades.yml");
        if (!file.exists()) {
            plugin.saveResource("upgrades.yml", false);
        }
        Definitions definitions = parse(YamlConfiguration.loadConfiguration(file),
                message -> plugin.getLogger().warning(message));
        // Publish the whole table at once so readers on other threads never see a half-built track.
        baseMembers = definitions.baseMembers;
        tiers = definitions.tiers;
        paymentSource = definitions.paymentSource;
        enabled = definitions.enabled;
    }

    /**
     * Whose money pays the money part of an upgrade. {@code PLAYER} charges the leader's Vault wallet and is the
     * default; {@code BANK} charges the clan bank; {@code BOTH} uses the bank when it covers the cost and the
     * wallet otherwise.
     */
    public enum PaymentSource {
        PLAYER, BANK, BOTH;

        static PaymentSource parse(Object value) {
            if (value == null) return PLAYER;
            for (PaymentSource source : values()) {
                if (source.name().equalsIgnoreCase(String.valueOf(value).trim())) return source;
            }
            throw new IllegalArgumentException("payment-source must be player, bank or both: " + value);
        }
    }

    /** The account a single purchase's money is taken from. {@code NONE} means nothing can pay it. */
    enum Funds { NONE, WALLET, BANK }

    /** Pure rule for {@link PaymentSource}: picks the account that pays {@code money} for this buyer. */
    static Funds chooseFunds(PaymentSource source, boolean leader, boolean bankPermitted, double bankBalance, double money) {
        // NaN and infinite prices never reach a wallet or the bank: NaN fails every comparison below.
        if (!Double.isFinite(money) || money <= 0) return Funds.NONE;
        boolean bankCovers = bankPermitted && bankBalance >= money;
        switch (source) {
            case BANK:
                return bankCovers ? Funds.BANK : Funds.NONE;
            case BOTH:
                if (bankCovers) return Funds.BANK;
                return leader ? Funds.WALLET : Funds.NONE;
            case PLAYER:
            default:
                return leader ? Funds.WALLET : Funds.NONE;
        }
    }

    /**
     * Parses upgrades.yml without a running server so the bundled file and the
     * disabled toggle can be exercised by unit tests.
     */
    static Definitions parse(YamlConfiguration config, Consumer<String> warnings) {
        Map<UpgradeType, List<Tier>> parsed = new EnumMap<>(UpgradeType.class);
        for (UpgradeType type : UpgradeType.values()) {
            List<Tier> levels = new ArrayList<>();
            for (Map<?, ?> entry : config.getMapList("upgrades." + type.key() + ".levels")) {
                try {
                    int previous = levels.isEmpty() ? 0 : levels.get(levels.size() - 1).value;
                    levels.add(parseLevel(type, entry, previous));
                } catch (IllegalArgumentException exception) {
                    warnings.accept("Invalid MineClans " + type.key() + " level "
                            + (levels.size() + 1) + ": " + exception.getMessage());
                    break;
                }
            }
            parsed.put(type, levels);
        }
        PaymentSource source = PaymentSource.PLAYER;
        try {
            source = PaymentSource.parse(config.get("payment-source"));
        } catch (IllegalArgumentException exception) {
            warnings.accept("Invalid MineClans upgrades " + exception.getMessage() + "; using player");
        }
        return new Definitions(config.getBoolean("enabled", true),
                Math.max(1, config.getInt("base_member_cap", 5)), parsed, source);
    }

    public static final class Definitions {
        public final boolean enabled;
        public final int baseMembers;
        public final Map<UpgradeType, List<Tier>> tiers;
        public final PaymentSource paymentSource;

        Definitions(boolean enabled, int baseMembers, Map<UpgradeType, List<Tier>> tiers, PaymentSource paymentSource) {
            this.enabled = enabled;
            this.baseMembers = baseMembers;
            this.tiers = tiers;
            this.paymentSource = paymentSource;
        }
    }

    public PaymentSource paymentSource() {
        return paymentSource;
    }

    /**
     * Parses one level and verifies it raises the effect above {@code previous}.
     * Used by {@link #reload()} so an invalid level is skipped, never applied.
     */
    static Tier parseLevel(UpgradeType type, Map<?, ?> entry, int previous) {
        Tier tier = parseTier(entry);
        int minimum = previous > 0 ? previous : (type == UpgradeType.CHEST_PAGES ? 1 : 0);
        if (tier.value <= minimum) {
            throw new IllegalArgumentException("effect must increase from " + minimum);
        }
        return tier;
    }

    static Tier parseTier(Map<?, ?> entry) {
        Map<?, ?> requirements = values(entry.get("requirements"));
        List<UpgradeItemRequirement> items = new ArrayList<>();
        Object configuredItems = requirements.get("items");
        if (configuredItems != null) {
            if (!(configuredItems instanceof List)) {
                throw new IllegalArgumentException("items must be a list");
            }
            for (Object object : (List<?>) configuredItems) {
                Map<?, ?> item = values(object);
                Material material = MaterialFallbacks.lookup(String.valueOf(item.get("material")),
                        Material::matchMaterial);
                int amount = integer(item.get("amount"), 0);
                if (material == null || material == Material.AIR || amount <= 0) {
                    throw new IllegalArgumentException("invalid item requirement: " + item);
                }
                Integer customModelData = item.get("custom-model-data") == null
                        ? null : integer(item.get("custom-model-data"), 0);
                items.add(new UpgradeItemRequirement(material, amount, text(item.get("name")),
                        text(item.get("lore-contains")), customModelData));
            }
        }
        int value = integer(entry.get("value"), -1);
        if (value <= 0) {
            throw new IllegalArgumentException("level value must be a positive integer: " + entry.get("value"));
        }
        return new Tier(value, number(requirements.get("money"), 0),
                integer(requirements.get("min_members"), 0), integer(requirements.get("min_kills"), 0), items);
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Map<?, ?> values(Object value) {
        if (value == null) return Collections.emptyMap();
        if (value instanceof ConfigurationSection) return ((ConfigurationSection) value).getValues(false);
        if (value instanceof Map) return (Map<?, ?>) value;
        throw new IllegalArgumentException("expected a mapping");
    }

    private static double number(Object value, double fallback) {
        double amount = value == null ? fallback : Double.parseDouble(value.toString());
        if (!Double.isFinite(amount) || amount < 0) throw new IllegalArgumentException("invalid value: " + value);
        return amount;
    }

    private static int integer(Object value, int fallback) {
        double amount = number(value, fallback);
        if (amount > Integer.MAX_VALUE || amount != (int) amount) {
            throw new IllegalArgumentException("expected a non-negative integer: " + amount);
        }
        return (int) amount;
    }

    public static final class Tier {
        public final int value;
        private final double money;
        private final int members;
        private final int kills;
        private final List<UpgradeItemRequirement> items;

        Tier(int value, double money, int members, int kills, List<UpgradeItemRequirement> items) {
            this.value = value;
            this.money = money;
            this.members = members;
            this.kills = kills;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }
    }

    public static final class Requirement {
        /** English text, used when the catalog has no line for {@link #key}. */
        public final String label;
        /** Catalog suffix under {@code menus.upgrades.label.}: money, money_unavailable, members, kills or item. */
        public final String key;
        /** The number or item text substituted for {@code %value%} in the catalog line. */
        public final String value;
        public final boolean passed;

        Requirement(String key, String value, String label, boolean passed) {
            this.key = key;
            this.value = value;
            this.label = label;
            this.passed = passed;
        }

        /** The player-facing line in the viewer's language; falls back to the English label. */
        public String localize(java.util.function.Function<String, String> catalog) {
            String path = "menus.upgrades.label." + key;
            String line = catalog.apply(path);
            return line == null || line.isEmpty() || line.equals(path) ? label : line.replace("%value%", value);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int levels(UpgradeType type) {
        List<Tier> levels = tiers.get(type);
        return levels == null ? 0 : levels.size();
    }

    public int effect(Faction faction, UpgradeType type) {
        if (!enabled) return 0;
        return levelEffect(tiers.get(type), faction.getUpgradeLevel(type));
    }

    /** Effect of the given purchased level; levels past the end of the track clamp to the last tier. */
    static int levelEffect(List<Tier> levels, int purchased) {
        int level = Math.min(Math.max(0, purchased), levels.size());
        return level > 0 ? levels.get(level - 1).value : 0;
    }

    /**
     * Member cap is the configured base plus the purchased member tier. The base applies on
     * its own even when no member_cap levels are configured, so a missing track never removes the cap.
     */
    public int memberCap(Faction faction) {
        if (!enabled) return Integer.MAX_VALUE;
        return memberCap(baseMembers, effect(faction, UpgradeType.MEMBER_CAP));
    }

    static int memberCap(int base, int effect) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, base) + Math.max(0, effect));
    }

    public Tier nextTier(Faction faction, UpgradeType type) {
        if (!enabled) return null;
        return nextTier(tiers.get(type), faction.getUpgradeLevel(type));
    }

    static Tier nextTier(List<Tier> levels, int purchased) {
        int level = Math.max(0, purchased);
        return level < levels.size() ? levels.get(level) : null;
    }

    public List<Requirement> canUpgrade(Faction faction, Player leader, Tier tier) {
        boolean leaderOfClan = isLeader(faction, leader);
        boolean bankPermitted = canUseBank(faction, leader);
        Funds funds = chooseFunds(paymentSource, leaderOfClan, bankPermitted, faction.getBalance(), tier.money);
        Double balance;
        if (paymentSource == PaymentSource.BANK) {
            balance = bankPermitted ? faction.getBalance() : null;
        } else if (funds == Funds.BANK) {
            balance = faction.getBalance();
        } else {
            Wallet wallet = tier.money > 0 && leaderOfClan ? wallets.apply(leader) : null;
            balance = wallet == null ? null : wallet.balance();
        }
        return canUpgrade(tier, faction.getMembers().size(), faction.getKills(), balance,
                Facts.listOf(storage(leader)));
    }

    /**
     * Whether this player may spend clan bank money on upgrades: a clan member whose role holds the
     * {@code withdraw} permission in RolesService (leaders always do, officers by default).
     */
    public boolean canUseBank(Faction faction, Player player) {
        FactionPlayer profile = plugin.getAPI().getFactionPlayer(player);
        RolesService roles = plugin.getRolesService();
        return profile != null && profile.getFaction() == faction && roles != null && roles.can(profile, "withdraw");
    }

    /** Whether the player may open the purchase flow: the clan leader, or a bank-permitted member when the bank can pay. */
    public boolean canPurchase(Faction faction, Player player) {
        return isLeader(faction, player) || paymentSource != PaymentSource.PLAYER && canUseBank(faction, player);
    }

    static List<Requirement> canUpgrade(Tier tier, int members, int kills, Double balance, List<Facts> stacks) {
        List<Requirement> results = new ArrayList<>();
        boolean vaultMissing = tier.money > 0 && balance == null;
        String money = formatMoney(tier.money);
        results.add(new Requirement(vaultMissing ? "money_unavailable" : "money", money,
                "Money: " + money + (vaultMissing ? " (Vault unavailable)" : ""),
                tier.money == 0 || balance != null && balance >= tier.money));
        results.add(new Requirement("members", String.valueOf(tier.members), "Members: " + tier.members,
                members >= tier.members));
        results.add(new Requirement("kills", String.valueOf(tier.kills), "Kills: " + tier.kills, kills >= tier.kills));
        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(tier.items, stacks);
        for (int index = 0; index < tier.items.size(); index++) {
            UpgradeItemRequirement item = tier.items.get(index);
            String text = item.amount + " " + item.describe();
            results.add(new Requirement("item", text, text, allocation.satisfied(index)));
        }
        return results;
    }

    /** The player-facing text of each requirement that is not met, in the order the menu shows them. */
    static List<String> unmetLabels(List<Requirement> requirements, Function<String, String> catalog) {
        List<String> labels = new ArrayList<>();
        for (Requirement requirement : requirements) {
            if (!requirement.passed) labels.add(requirement.localize(catalog));
        }
        return labels;
    }

    /** Shows whole amounts without a trailing ".0" (1000.0 becomes 1000, 1000.5 stays). */
    static String formatMoney(double amount) {
        // Past 1e18 a (long) cast saturates, so such amounts keep the plain double form.
        boolean whole = amount == Math.rint(amount) && Math.abs(amount) < 1e18;
        return whole ? String.valueOf((long) amount) : String.valueOf(amount);
    }

    private static ItemStack[] storage(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        // The first 36 slots are the hotbar and main inventory on both legacy and modern Bukkit.
        return Arrays.copyOf(contents, Math.min(36, contents.length));
    }

    private static void takeItems(PlayerInventory inventory, ItemStack[] contents, List<UpgradeItemRequirement> cost,
            List<ItemStack> taken) {
        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(cost, Facts.listOf(contents));
        if (!allocation.complete()) throw new IllegalStateException("Upgrade items changed during payment");
        for (int slot = 0; slot < contents.length; slot++) {
            int owed = allocation.removed(slot);
            if (owed <= 0) continue;
            ItemStack item = contents[slot];
            ItemStack removed = item.clone();
            removed.setAmount(owed);
            ItemStack leftover = item.clone();
            leftover.setAmount(item.getAmount() - owed);
            inventory.setItem(slot, owed == item.getAmount() ? null : leftover);
            taken.add(removed);
        }
    }

    public boolean isLeader(Faction faction, Player player) {
        FactionPlayer profile = plugin.getAPI().getFactionPlayer(player);
        return profile != null && profile.getFaction() == faction && player.getUniqueId().equals(faction.getOwner());
    }

    public void upgrade(Faction faction, Player player, UpgradeType type, Tier requested, Runnable refresh) {
        MineClans.runForEntity(player, () -> purchase(faction, player, type, requested, refresh));
    }

    private void purchase(Faction faction, Player player, UpgradeType type, Tier requested, Runnable refresh) {
        if (!enabled || !player.hasPermission(PERMISSION) || !canPurchase(faction, player)) {
            player.sendMessage(plugin.getMessages(player).getText("features.upgrades.leader-only"));
            plugin.getSounds().playUpgradeFail(player);
            return;
        }
        if (!faction.beginUpgrade()) return;
        int expected = faction.getUpgradeLevel(type);
        Tier tier = nextTier(faction, type);
        if (tier == null || tier != requested || faction.getUpgradeLevel(type) != expected) {
            endAndRefuse(faction, player, refresh);
            return;
        }
        if (EventDispatcher.fireCancellable(
                new UpgradeEvent(player, faction, type, expected, expected + 1))) {
            faction.endUpgrade();
            refresh.run();
            return;
        }
        Purchase purchase = new Purchase(faction, player, type, expected, tier, refresh);
        if (!charge(purchase)) return;
        submit(purchase);
    }

    /** One purchase attempt, carried from validation through charge and write to the outcome. */
    private static final class Purchase {
        final Faction faction;
        final Player player;
        final UpgradeType type;
        final int expected;
        final Tier tier;
        final Runnable refresh;
        final UUID playerId;
        final UUID factionId;
        final List<ItemStack> taken = new ArrayList<>();
        /** A clan level upgrade point waives the money requirement of this tier. Set by {@link #charge}. */
        boolean paidWithPoint;
        Wallet wallet;
        boolean charged;
        boolean chargedBank;

        Purchase(Faction faction, Player player, UpgradeType type, int expected, Tier tier, Runnable refresh) {
            this.faction = faction;
            this.player = player;
            this.type = type;
            this.expected = expected;
            this.tier = tier;
            this.refresh = refresh;
            this.playerId = player.getUniqueId();
            this.factionId = faction.getId();
        }

        /** The wallet that paid for this attempt, or null when it was not paid from the wallet. */
        Wallet paidFrom() {
            return charged ? wallet : null;
        }
    }

    /** Ends the attempt, plays the failure sound and refreshes the menu. Used when the request no longer matches. */
    private void endAndRefuse(Faction faction, Player player, Runnable refresh) {
        faction.endUpgrade();
        plugin.getSounds().playUpgradeFail(player);
        refresh.run();
    }

    /**
     * Step 2: checks the requirements and takes the price (point, bank or wallet) and the items. Returns false
     * when the attempt was refused, with the reason already told to the player. Any money taken is put back
     * here when a payment step throws.
     */
    private boolean charge(Purchase purchase) {
        Faction faction = purchase.faction;
        Player player = purchase.player;
        Tier tier = purchase.tier;
        // A clan level upgrade point waives the money requirement of one tier.
        ClanLevelService levels = plugin.getClanLevelService();
        purchase.paidWithPoint = tier.money > 0 && levels != null && levels.upgradePoints(faction) > 0;
        boolean bankPermitted = canUseBank(faction, player);
        boolean leaderOfClan = isLeader(faction, player);
        try {
            Funds funds = purchase.paidWithPoint ? Funds.NONE
                    : chooseFunds(paymentSource, leaderOfClan, bankPermitted, faction.getBalance(), tier.money);
            purchase.wallet = funds == Funds.WALLET ? wallets.apply(player) : null;
            ItemStack[] contents = storage(player);
            Double balance = purchase.paidWithPoint ? Double.valueOf(tier.money)
                    : funds == Funds.BANK ? Double.valueOf(faction.getBalance())
                    : purchase.wallet == null ? null : purchase.wallet.balance();
            List<Requirement> requirements = canUpgrade(tier, faction.getMembers().size(), faction.getKills(), balance,
                    Facts.listOf(contents));
            // Name the unmet requirements first, so a click that fails on members or items says why.
            List<String> missing = unmetLabels(requirements, key -> plugin.getMessages(player).getText(key));
            if (!missing.isEmpty()) {
                faction.endUpgrade();
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.unmet",
                        "%missing%", String.join(", ", missing)));
                plugin.getSounds().playUpgradeFail(player);
                purchase.refresh.run();
                return false;
            }
            if (funds == Funds.BANK && !(purchase.chargedBank = chargeBank(faction, player, tier.money))
                    || funds == Funds.WALLET && tier.money > 0
                            && !(purchase.charged = purchase.wallet.withdraw(tier.money))) {
                faction.endUpgrade();
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.declined"));
                plugin.getSounds().playUpgradeFail(player);
                purchase.refresh.run();
                return false;
            }
            takeItems(player.getInventory(), purchase.charged ? storage(player) : contents, tier.items, purchase.taken);
            return true;
        } catch (RuntimeException error) {
            faction.endUpgrade();
            if (purchase.chargedBank) returnToBank(faction, player, tier.money);
            refund(player, purchase.paidFrom(), tier.money, purchase.taken);
            plugin.getLogger().log(Level.WARNING, "MineClans upgrade payment failed", error);
            return false;
        }
    }

    /**
     * Step 3: hands the tier advance to the database thread. A refused or failed write refunds the money on
     * the completion path ({@link #settle}). A rejected submission refunds here.
     */
    private void submit(Purchase purchase) {
        Faction faction = purchase.faction;
        Player player = purchase.player;
        CompletableFuture<Boolean> write;
        try {
            // A clan marked for disbanding must not gain an upgrade row: the ticket is refused, the purchase is
            // refunded, and an admitted write keeps the disband waiting until it has finished.
            write = plugin.getDatabaseExecutor().supply(() -> {
                DisbandTombstones.WriteTicket ticket = plugin.getDisbandTombstones().begin(purchase.factionId);
                if (ticket == null) {
                    return false;
                }
                try {
                    return advanceTier(purchase);
                } finally {
                    ticket.close();
                }
            });
        } catch (RejectedExecutionException error) {
            faction.endUpgrade();
            if (purchase.chargedBank) returnToBank(faction, player, purchase.tier.money);
            refund(player, purchase.paidFrom(), purchase.tier.money, purchase.taken);
            return;
        }
        write.whenComplete((applied, error) -> settle(purchase, applied, error));
    }

    /**
     * Runs on the database thread: spends the clan point if one waived the price, then moves the tier row.
     * Returns whether the tier advanced. A point spent for a refused or failed advance is restored.
     */
    private boolean advanceTier(Purchase purchase) {
        Faction faction = purchase.faction;
        UUID factionId = purchase.factionId;
        ClanLevelService levels = plugin.getClanLevelService();
        // The point is spent before the tier row moves. spendPoints reports false when the clan no
        // longer has a point, and then the purchase is refused instead of being granted for free.
        if (purchase.paidWithPoint && !levels.spendPoints(faction, 1)) {
            return false;
        }
        boolean applied;
        try {
            applied = plugin.getDatabaseProvider().getUpgradeDAO()
                    .advance(factionId, purchase.playerId, purchase.type, purchase.expected);
        } catch (RuntimeException error) {
            if (purchase.paidWithPoint) {
                levels.restorePoints(faction, 1);
            }
            throw error;
        }
        if (applied) {
            faction.setUpgradeLevel(purchase.type, purchase.expected + 1);
        } else {
            // The tier did not advance (lost race), so the point that was spent comes back.
            if (purchase.paidWithPoint) {
                levels.restorePoints(faction, 1);
            }
            faction.mergeUpgradeLevels(plugin.getDatabaseProvider().getUpgradeDAO().load(factionId));
        }
        return applied;
    }

    /** Step 4 and 5: on success announces the upgrade; otherwise stores the refund and tells the player. */
    private void settle(Purchase purchase, Boolean applied, Throwable error) {
        Faction faction = purchase.faction;
        Player player = purchase.player;
        UUID factionId = purchase.factionId;
        int expected = purchase.expected;
        faction.endUpgrade();
        if (Boolean.TRUE.equals(applied)) {
            // Logged once, here, as the purchase. The money (bank or wallet) is not logged separately.
            AuditLogFeature.record(faction, player.getName(), "upgrade",
                    purchase.type + " " + expected + " -> " + (expected + 1));
            plugin.getRedisProvider().publishUpdate("faction", factionId, "upgradeLevels");
            MineClans.runForEntity(player, () -> {
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.purchased", "%upgrade%",
                        purchase.type.title, "%level%", String.valueOf(expected + 1)));
                plugin.getSounds().playUpgradeSuccess(player);
                purchase.refresh.run();
            });
            return;
        }
        if (error != null) plugin.getLogger().log(Level.WARNING, "MineClans upgrade save failed", error);
        boolean paidFromBank = purchase.chargedBank;
        boolean moneyCharged = purchase.paidFrom() != null || paidFromBank;
        storeRefund(player, factionId, paidFromBank ? UpgradeRefund.Funds.CLAN_BANK : UpgradeRefund.Funds.WALLET,
                moneyCharged ? purchase.tier.money : 0, purchase.taken);
        plugin.getSchedulerProvider().runTaskForEntity(player, () -> {
            if (!player.isOnline()) return;
            player.sendMessage(plugin.getMessages(player).getText("features.upgrades.not-saved"));
            plugin.getSounds().playUpgradeFail(player);
            purchase.refresh.run();
        }, null, 1);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        payOut(event.getPlayer());
    }

    /** Pays every refund the player is owed. The database is read first, then the player is paid, then rows are removed. */
    private void payOut(Player player) {
        UUID playerId = player.getUniqueId();
        CompletableFuture<List<UpgradeRefund>> claim;
        try {
            // Rows are removed inside this database task, before the player is paid. See UpgradeRefundQueue.
            claim = plugin.getDatabaseExecutor().supply(() -> refunds.claimForDelivery(playerId));
        } catch (RejectedExecutionException error) {
            return; // Shutting down: the rows stay stored and are paid at the next join.
        }
        claim.whenComplete((claimed, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "MineClans could not load pending upgrade refunds", error);
                return;
            }
            if (claimed == null || claimed.isEmpty()) return;
            MineClans.runForEntity(player, () -> settlePayout(player, claimed));
        });
    }

    private void settlePayout(Player player, List<UpgradeRefund> claimed) {
        boolean[] delivered = new boolean[claimed.size()];
        for (int index = 0; index < claimed.size(); index++) {
            UpgradeRefund refund = claimed.get(index);
            try {
                delivered[index] = player.isOnline() && deliver(player, refund);
            } catch (RuntimeException error) {
                plugin.getLogger().log(Level.SEVERE, "MineClans could not pay out upgrade refund " + refund.id, error);
            }
        }
        try {
            plugin.getDatabaseExecutor().run(() -> writeBack(claimed, delivered));
        } catch (RejectedExecutionException error) {
            // Shutting down: write the undelivered refunds back on this thread so they are not lost.
            writeBack(claimed, delivered);
        }
    }

    /** Undelivered refunds go back to the store; delivered ones were already removed before payment. */
    private void writeBack(List<UpgradeRefund> claimed, boolean[] delivered) {
        for (int index = 0; index < claimed.size(); index++) {
            UpgradeRefund refund = claimed.get(index);
            try {
                refunds.settle(refund, delivered[index]);
            } catch (RuntimeException error) {
                plugin.getLogger().log(Level.SEVERE, "MineClans could not write back upgrade refund " + refund.id
                        + " for " + refund.playerId + "; it is kept in memory for this session", error);
            }
        }
    }

    /**
     * Retries refunds that are only held in memory because the store was unavailable. Called on shutdown,
     * before the database executor stops. Returns how many are still memory-only.
     */
    public int flushRefunds() {
        return refunds.persistUnsaved();
    }

    /**
     * Pays one refund on the player's thread. Returns false only when nothing was paid, so the refund is written
     * back. Once money or items have moved the refund counts as delivered, even if a later message fails;
     * otherwise a write-back would pay it a second time.
     */
    private boolean deliver(Player player, UpgradeRefund refund) {
        // A clan being disbanded has no bank left to pay into (its balance is deleted with it), so its refund is
        // paid to the player's wallet instead of being deposited into a row that is about to disappear.
        boolean toBank = refund.funds == UpgradeRefund.Funds.CLAN_BANK && refund.money > 0
                && !plugin.getDisbandTombstones().isDisbanded(refund.factionId);
        Wallet wallet = null;
        if (toBank) {
            Faction bank = plugin.getFactionManager().getFactionIfCached(refund.factionId);
            if (bank == null || !plugin.getFactionManager().deposit(refund.factionId, refund.money)) return false;
            try {
                plugin.getFactionManager().saveFactionToDatabase(bank);
                plugin.getRedisProvider().deposit(refund.factionId, refund.money);
            } catch (RuntimeException error) {
                plugin.getLogger().log(Level.WARNING, "MineClans could not save the clan bank after a refund", error);
            }
            recordBank(refund.factionId, player.getUniqueId(), player.getName(), "refund", refund.money);
        } else if (refund.money > 0) {
            wallet = wallets.apply(player);
            if (wallet == null) return false; // Vault is unavailable: write the refund back for a later join.
        }
        List<ItemStack> items = decodeItems(refund.items);
        refund(player, wallet, toBank ? 0 : refund.money, items);
        try {
            if (toBank) {
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.refunded-bank",
                        "%money%", formatMoney(refund.money)));
            } else {
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.refunded",
                        "%money%", formatMoney(refund.money), "%items%", String.valueOf(items.size())));
            }
        } catch (RuntimeException error) {
            plugin.getLogger().log(Level.WARNING, "MineClans paid an upgrade refund but could not send the notice", error);
        }
        return true;
    }

    private void storeRefund(Player player, UUID factionId, UpgradeRefund.Funds funds, double money, List<ItemStack> taken) {
        UUID playerId = player.getUniqueId();
        CompletableFuture<Void> stored;
        try {
            stored = plugin.getDatabaseExecutor().run(() -> {
                UpgradeRefund refund = UpgradeRefund.create(playerId, factionId, funds, money, encodeItems(taken));
                refunds.add(refund);
            });
        } catch (RejectedExecutionException error) {
            UpgradeRefund refund = UpgradeRefund.create(playerId, factionId, funds, money, encodeItems(taken));
            refunds.add(refund);
            stored = CompletableFuture.completedFuture(null);
        }
        stored.whenComplete((ignored, error) -> payOut(player));
    }

    private void refund(Player player, Wallet wallet, double money, List<ItemStack> taken) {
        for (ItemStack item : taken) {
            for (ItemStack overflow : player.getInventory().addItem(item).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), overflow);
            }
        }
        if (wallet != null && !wallet.deposit(money)) {
            plugin.getLogger().severe("MineClans could not refund " + money + " to " + player.getUniqueId());
        }
    }

    /**
     * Takes the tier's money from the clan bank on the player's thread. Fires a cancellable
     * {@link BankTransactionEvent} first and writes a banklog row. Returns false, with nothing moved,
     * when the event is cancelled or the bank cannot cover the amount.
     */
    private boolean chargeBank(Faction faction, Player player, double money) {
        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.WITHDRAW, money))) {
            return false;
        }
        if (!plugin.getFactionManager().withdraw(faction.getId(), money)) return false;
        // The money has moved, so a bookkeeping failure below must not undo the charge or refund the buyer twice.
        try {
            plugin.getFactionManager().saveFactionToDatabase(faction);
            plugin.getRedisProvider().withdraw(faction.getId(), money);
        } catch (RuntimeException error) {
            plugin.getLogger().log(Level.WARNING, "MineClans could not save the clan bank after an upgrade", error);
        }
        recordBank(faction.getId(), player.getUniqueId(), player.getName(), "upgrade", money);
        return true;
    }

    /** Puts back money a bank-paid upgrade took, when the purchase fails before it is saved. */
    private void returnToBank(Faction faction, Player player, double money) {
        if (!plugin.getFactionManager().deposit(faction.getId(), money)) {
            plugin.getLogger().severe("MineClans could not return " + money + " to the clan bank of " + faction.getId());
            return;
        }
        plugin.getFactionManager().saveFactionToDatabase(faction);
        plugin.getRedisProvider().deposit(faction.getId(), money);
        recordBank(faction.getId(), player.getUniqueId(), player.getName(), "refund", money);
    }

    /** Appends one banklog row on the database thread. No-op when banklog is disabled. */
    private void recordBank(UUID factionId, UUID playerId, String playerName, String action, double amount) {
        if (plugin.getConfigService() == null || !plugin.getConfigService().isEnabled("banklog")) return;
        long now = System.currentTimeMillis();
        try {
            plugin.getDatabaseExecutor().run(() -> plugin.getDatabaseProvider().getBankLogDAO()
                    .insert(factionId, playerId, playerName, action, amount, now))
                    .exceptionally(error -> {
                        plugin.getLogger().log(Level.WARNING, "MineClans could not record a bank entry", error);
                        return null;
                    });
        } catch (RejectedExecutionException error) {
            plugin.getLogger().log(Level.WARNING, "MineClans could not record a bank entry", error);
        }
    }

    /** Items are stored as the Bukkit YAML form so every field, including meta, survives a restart. */
    static String encodeItems(List<ItemStack> items) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("items", items);
        return yaml.saveToString();
    }

    static List<ItemStack> decodeItems(String text) {
        if (text == null || text.trim().isEmpty()) return new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException error) {
            throw new IllegalStateException("Stored upgrade refund items are unreadable", error);
        }
        List<ItemStack> items = new ArrayList<>();
        for (Object entry : yaml.getList("items", Collections.emptyList())) {
            if (entry instanceof ItemStack) items.add((ItemStack) entry);
        }
        return items;
    }

    private UpgradeRefundQueue.Store refundStore() {
        return new UpgradeRefundQueue.Store() {
            @Override
            public void insert(UpgradeRefund refund) {
                plugin.getDatabaseProvider().getUpgradeRefundDAO().insert(refund);
            }

            @Override
            public List<UpgradeRefund> pendingFor(UUID playerId) {
                return plugin.getDatabaseProvider().getUpgradeRefundDAO().pendingFor(playerId);
            }

            @Override
            public void delete(UpgradeRefund refund) {
                plugin.getDatabaseProvider().getUpgradeRefundDAO().delete(refund.playerId, refund.id);
            }
        };
    }

    private interface Wallet {
        double balance();
        boolean withdraw(double amount);
        boolean deposit(double amount);
    }

    private static Function<Player, Wallet> vaultWallets(MineClans plugin) {
        return player -> {
            Economy economy = plugin.getVaultEconomy();
            if (economy == null) return null;
            // Every Vault call runs on the server thread: upgrades are bought from menus and async continuations alike.
            EconomyThread vault = EconomyThread.server();
            return new Wallet() {
                public double balance() { return vault.await(() -> economy.getBalance(player)); }
                public boolean withdraw(double amount) {
                    return vault.await(() -> economy.withdrawPlayer(player, amount).transactionSuccess());
                }
                public boolean deposit(double amount) {
                    return vault.await(() -> economy.depositPlayer(player, amount).transactionSuccess());
                }
            };
        };
    }
}
