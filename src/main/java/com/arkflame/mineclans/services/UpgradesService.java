package com.arkflame.mineclans.services;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.UpgradeEvent;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

import net.milkbowl.vault.economy.Economy;

public class UpgradesService implements Listener {
    public static final String PERMISSION = "mineclans.upgrades";
    private final MineClans plugin;
    private volatile boolean enabled;
    private volatile int baseMembers;
    private volatile Map<UpgradeType, List<Tier>> tiers = new EnumMap<>(UpgradeType.class);
    private final Map<UUID, Consumer<Player>> refunds = new ConcurrentHashMap<>();
    private final Function<Player, Wallet> wallets;

    public UpgradesService(MineClans plugin) {
        this.plugin = plugin;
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
        enabled = definitions.enabled;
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
        return new Definitions(config.getBoolean("enabled", true),
                Math.max(1, config.getInt("base_member_cap", 5)), parsed);
    }

    public static final class Definitions {
        public final boolean enabled;
        public final int baseMembers;
        public final Map<UpgradeType, List<Tier>> tiers;

        Definitions(boolean enabled, int baseMembers, Map<UpgradeType, List<Tier>> tiers) {
            this.enabled = enabled;
            this.baseMembers = baseMembers;
            this.tiers = tiers;
        }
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
        Map<Material, Integer> items = new LinkedHashMap<>();
        Object configuredItems = requirements.get("items");
        if (configuredItems != null) {
            if (!(configuredItems instanceof List)) {
                throw new IllegalArgumentException("items must be a list");
            }
            for (Object object : (List<?>) configuredItems) {
                Map<?, ?> item = values(object);
                Material material = Material.matchMaterial(String.valueOf(item.get("material")));
                int amount = integer(item.get("amount"), 0);
                if (material == null || material == Material.AIR || amount <= 0
                        || amount > Integer.MAX_VALUE - items.getOrDefault(material, 0)) {
                    throw new IllegalArgumentException("invalid item requirement: " + item);
                }
                items.merge(material, amount, Integer::sum);
            }
        }
        int value = integer(entry.get("value"), -1);
        if (value <= 0) {
            throw new IllegalArgumentException("level value must be a positive integer: " + entry.get("value"));
        }
        return new Tier(value, number(requirements.get("money"), 0),
                integer(requirements.get("min_members"), 0), integer(requirements.get("min_kills"), 0), items);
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
        private final Map<Material, Integer> items;

        Tier(int value, double money, int members, int kills, Map<Material, Integer> items) {
            this.value = value;
            this.money = money;
            this.members = members;
            this.kills = kills;
            this.items = items;
        }
    }

    public static final class Requirement {
        public final String label;
        public final boolean passed;

        Requirement(String label, boolean passed) {
            this.label = label;
            this.passed = passed;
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
        Wallet wallet = tier.money > 0 ? wallets.apply(leader) : null;
        return canUpgrade(tier, faction.getMembers().size(), faction.getKills(),
                wallet == null ? null : wallet.balance(), countItems(storage(leader)));
    }

    static List<Requirement> canUpgrade(Tier tier, int members, int kills, Double balance,
            Map<Material, Integer> items) {
        List<Requirement> results = new ArrayList<>();
        results.add(new Requirement("Money: " + formatMoney(tier.money) + (tier.money > 0 && balance == null ? " (Vault unavailable)" : ""),
                tier.money == 0 || balance != null && balance >= tier.money));
        results.add(new Requirement("Members: " + tier.members, members >= tier.members));
        results.add(new Requirement("Kills: " + tier.kills, kills >= tier.kills));
        tier.items.forEach((material, amount) -> results.add(new Requirement(amount + " " + material.name(),
                items.getOrDefault(material, 0) >= amount)));
        return results;
    }

    /** Shows whole amounts without a trailing ".0" (1000.0 becomes 1000, 1000.5 stays). */
    static String formatMoney(double amount) {
        return amount == Math.rint(amount) ? String.valueOf((long) amount) : String.valueOf(amount);
    }

    private static ItemStack[] storage(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        // The first 36 slots are the hotbar and main inventory on both legacy and modern Bukkit.
        return Arrays.copyOf(contents, Math.min(36, contents.length));
    }

    private static Map<Material, Integer> countItems(ItemStack[] contents) {
        Map<Material, Integer> counts = new EnumMap<>(Material.class);
        for (ItemStack item : contents) {
            if (item != null) counts.merge(item.getType(), item.getAmount(), Integer::sum);
        }
        return counts;
    }

    private static void takeItems(PlayerInventory inventory, ItemStack[] contents, Map<Material, Integer> cost,
            List<ItemStack> taken) {
        Map<Material, Integer> remaining = new LinkedHashMap<>(cost);
        for (int slot = 0; slot < contents.length && !remaining.isEmpty(); slot++) {
            ItemStack item = contents[slot];
            if (item == null || !remaining.containsKey(item.getType())) continue;
            int owed = remaining.get(item.getType());
            int amount = Math.min(owed, item.getAmount());
            ItemStack removed = item.clone();
            removed.setAmount(amount);
            ItemStack leftover = item.clone();
            leftover.setAmount(item.getAmount() - amount);
            inventory.setItem(slot, amount == item.getAmount() ? null : leftover);
            taken.add(removed);
            if (amount == owed) remaining.remove(item.getType());
            else remaining.put(item.getType(), owed - amount);
        }
        if (!remaining.isEmpty()) throw new IllegalStateException("Upgrade items changed during payment");
    }

    public boolean isLeader(Faction faction, Player player) {
        FactionPlayer profile = plugin.getAPI().getFactionPlayer(player);
        return profile != null && profile.getFaction() == faction && player.getUniqueId().equals(faction.getOwner());
    }

    public void upgrade(Faction faction, Player player, UpgradeType type, Tier requested, Runnable refresh) {
        MineClans.runForEntity(player, () -> purchase(faction, player, type, requested, refresh));
    }

    private void purchase(Faction faction, Player player, UpgradeType type, Tier requested, Runnable refresh) {
        if (!enabled || !player.hasPermission(PERMISSION) || !isLeader(faction, player)) {
            player.sendMessage(plugin.getMessages(player).getText("features.upgrades.leader-only"));
            plugin.getSounds().playUpgradeFail(player);
            return;
        }
        if (!faction.beginUpgrade()) return;
        int expected = faction.getUpgradeLevel(type);
        Tier tier = nextTier(faction, type);
        if (tier == null || tier != requested || faction.getUpgradeLevel(type) != expected) {
            faction.endUpgrade();
            plugin.getSounds().playUpgradeFail(player);
            refresh.run();
            return;
        }
        if (EventDispatcher.fireCancellable(
                new UpgradeEvent(player, faction, type, expected, expected + 1))) {
            faction.endUpgrade();
            refresh.run();
            return;
        }
        UUID playerId = player.getUniqueId();
        UUID factionId = faction.getId();
        Wallet wallet = null;
        List<ItemStack> taken = new ArrayList<>();
        boolean charged = false;
        // A clan level upgrade point waives the money requirement of one tier.
        ClanLevelService levels = plugin.getClanLevelService();
        boolean paidWithPoint = tier.money > 0 && levels != null && levels.upgradePoints(faction) > 0;
        try {
            wallet = tier.money > 0 && !paidWithPoint ? wallets.apply(player) : null;
            ItemStack[] contents = storage(player);
            if (canUpgrade(tier, faction.getMembers().size(), faction.getKills(),
                    paidWithPoint ? Double.valueOf(tier.money) : wallet == null ? null : wallet.balance(),
                    countItems(contents)).stream().anyMatch(r -> !r.passed)
                    || tier.money > 0 && !paidWithPoint && !(charged = wallet.withdraw(tier.money))) {
                faction.endUpgrade();
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.declined"));
                plugin.getSounds().playUpgradeFail(player);
                refresh.run();
                return;
            }
            takeItems(player.getInventory(), charged ? storage(player) : contents, tier.items, taken);
        } catch (RuntimeException error) {
            faction.endUpgrade();
            refund(player, charged ? wallet : null, tier.money, taken);
            plugin.getLogger().log(Level.WARNING, "MineClans upgrade payment failed", error);
            return;
        }

        Wallet paidFrom = charged ? wallet : null;
        CompletableFuture<Boolean> write;
        try {
            write = plugin.getDatabaseExecutor().supply(() -> {
                // Charge the point only once the tier row actually advanced, so
                // a lost race never consumes a point for nothing.
                boolean applied = plugin.getDatabaseProvider().getUpgradeDAO().advance(factionId, playerId, type, expected);
                if (applied) {
                    // The row has committed, so the purchase must stand even if the point bookkeeping
                    // fails afterwards; a failure there must not report the purchase as unsaved and refund it.
                    faction.setUpgradeLevel(type, expected + 1);
                    if (paidWithPoint) {
                        try {
                            levels.spendPoints(faction, 1);
                        } catch (RuntimeException error) {
                            plugin.getLogger().log(Level.WARNING, "MineClans could not spend a clan level point", error);
                        }
                    }
                } else {
                    faction.mergeUpgradeLevels(plugin.getDatabaseProvider().getUpgradeDAO().load(factionId));
                }
                return applied;
            });
        } catch (RejectedExecutionException error) {
            faction.endUpgrade();
            refund(player, paidFrom, tier.money, taken);
            return;
        }
        write.whenComplete((applied, error) -> {
            faction.endUpgrade();
            if (Boolean.TRUE.equals(applied)) {
                plugin.getRedisProvider().publishUpdate("faction", factionId, "upgradeLevels");
                MineClans.runForEntity(player, () -> {
                    player.sendMessage(plugin.getMessages(player).getText("features.upgrades.purchased", "%upgrade%", type.title, "%level%", String.valueOf(expected + 1)));
                    plugin.getSounds().playUpgradeSuccess(player);
                    refresh.run();
                });
                return;
            }
            if (error != null) plugin.getLogger().log(Level.WARNING, "MineClans upgrade save failed", error);
            Consumer<Player> restore = recipient -> refund(recipient, paidFrom, tier.money, taken);
            refunds.merge(playerId, restore, Consumer::andThen);
            plugin.getSchedulerProvider().runTaskForEntity(player, () -> {
                if (!player.isOnline()) return;
                applyRefund(player);
                player.sendMessage(plugin.getMessages(player).getText("features.upgrades.not-saved"));
                plugin.getSounds().playUpgradeFail(player);
                refresh.run();
            }, null, 1);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyRefund(event.getPlayer());
    }

    private void applyRefund(Player player) {
        Consumer<Player> restore = refunds.remove(player.getUniqueId());
        if (restore != null) restore.accept(player);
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

    private interface Wallet {
        double balance();
        boolean withdraw(double amount);
        boolean deposit(double amount);
    }

    private static Function<Player, Wallet> vaultWallets(MineClans plugin) {
        return player -> {
            Economy economy = plugin.getVaultEconomy();
            if (economy == null) return null;
            return new Wallet() {
                public double balance() { return economy.getBalance(player); }
                public boolean withdraw(double amount) { return economy.withdrawPlayer(player, amount).transactionSuccess(); }
                public boolean deposit(double amount) { return economy.depositPlayer(player, amount).transactionSuccess(); }
            };
        };
    }
}
