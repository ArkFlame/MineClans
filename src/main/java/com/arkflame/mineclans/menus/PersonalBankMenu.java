package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.services.BankClickGate;
import com.arkflame.mineclans.services.BankClickPolicy;
import com.arkflame.mineclans.services.BankMoveFlow;
import com.arkflame.mineclans.services.RoleGate;
import com.arkflame.mineclans.utils.NumberUtil;

import net.milkbowl.vault.economy.Economy;

/**
 * The personal bank: deposit and withdraw screens for the viewer's clan. Every click reads the plugin through
 * {@link Host}; the live server supplies {@link Host#live()}, and unit tests supply a fake.
 */
public final class PersonalBankMenu extends Menu {
    /** Everything the bank menus read from or do to the plugin. */
    interface Host {
        /** A catalog label (names, lore, titles), raw. */
        String label(Player who, String path);

        /** A catalog message (replies to the player). */
        String message(Player who, String path);

        int rows(int fallback);

        int number(String path, int fallback);

        Material material(String path, String fallback, String... legacy);

        short data(String path, short fallback);

        /** The clan the viewer belongs to right now, or null. */
        Faction clanOf(Player who);

        /** The viewer's clan profile, or null when the viewer has none. */
        FactionPlayer factionPlayer(Player who);

        /** The viewer's withdraw role right now. */
        boolean mayWithdraw(Player who);

        void send(Player who, String text);

        void playOpen(Player who);

        void runForEntity(Player who, Runnable task);

        void runForEntityLater(Player who, Runnable task, long delayTicks);

        /** The viewer's Vault balance, read on the server thread. Completes exceptionally when the read fails. */
        CompletableFuture<Double> vaultBalance(Player who);

        /** Moves money into the clan bank. Completes with a {@link BankMoveFlow} key; never completes exceptionally. */
        CompletableFuture<String> deposit(Player who, double amount);

        /** Moves money out of the clan bank. Completes with a {@link BankMoveFlow} key; never completes exceptionally. */
        CompletableFuture<String> withdraw(Player who, double amount);

        /** The plugin-backed host used by the server. */
        static Host live() {
            return new LiveHost();
        }
    }

    private final Player player;
    private final Host host;

    public PersonalBankMenu(Player player) {
        this(player, Host.live());
    }

    PersonalBankMenu(Player player, Host host) {
        super(host.label(player, "menus.personal_bank.title"), host.rows(4));
        this.player = player;
        this.host = host;
        Menu menu = this;
        border();
        // Setting the Deposit and Withdraw buttons
        setItem(host.number("deposit-slot", 11),
                new MenuItem(host.material("deposit-material", "CHEST"), 1, (short) 0,
                        label("menus.personal_bank.deposit.name"),
                        label("menus.personal_bank.deposit.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        openScreen(player, EnteringType.DEPOSIT, menu);
                    }
                });

        setItem(host.number("balance-slot", 13),
                new MenuItem(host.material("balance-material", "GOLD_INGOT"), 1, (short) 0,
                        label("menus.personal_bank.balance.name"), balanceLore()));

        setItem(host.number("withdraw-slot", 15),
                new MenuItem(host.material("withdraw-material", "HOPPER"), 1, (short) 0,
                        label("menus.personal_bank.withdraw.name"),
                        label("menus.personal_bank.withdraw.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        openScreen(player, EnteringType.WITHDRAWAL, menu);
                    }
                });

        // Set the close button
        setItem(host.number("close-slot", 31),
                new MenuItem(host.material("close-material", "BARRIER"), 1, (short) 0,
                        label("menus.personal_bank.close.name"),
                        label("menus.personal_bank.close.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        player.closeInventory();
                    }
                });

        host.playOpen(player);
    }

    /** Only a plain click opens a deposit or withdraw screen; the other click types are cancelled and ignored. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    /** A clan that no longer exists (or a player who left it) gets the no-faction line and the menu closes. */
    private void openScreen(Player who, EnteringType type, Menu back) {
        if (host.clanOf(who) == null) {
            host.send(who, host.message(who, "factions.bank.no_faction"));
            who.closeInventory();
            return;
        }
        new DepositWithdrawMenu(who, type, back, host).openInventory(who);
    }

    private void border() {
        Material pane = host.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        setBackground(pane, host.data("border-data", (short) 7), " ");
    }

    private List<String> balanceLore() {
        List<String> lore = new ArrayList<>();
        lore.add(label("menus.personal_bank.balance.lore"));
        Faction faction = host.clanOf(player);
        lore.add(label("menus.personal_bank.balance.value")
                .replace("%balance%", NumberUtil.formatBalance(faction == null ? 0 : faction.getBalance())));
        return lore;
    }

    private String label(String path) {
        return host.label(player, path);
    }

    /** The live host: every call goes to the running plugin, as the menu did before the seam. */
    private static final class LiveHost implements Host {
        private static MenuConfig bank() {
            return MenuConfig.load(MineClans.getInstance(), "bank");
        }

        @Override
        public String label(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getString(path);
        }

        @Override
        public String message(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getText(path);
        }

        @Override
        public int rows(int fallback) {
            return bank().rows(fallback);
        }

        @Override
        public int number(String path, int fallback) {
            return bank().number(path, fallback);
        }

        @Override
        public Material material(String path, String fallback, String... legacy) {
            return bank().material(path, fallback, legacy);
        }

        @Override
        public short data(String path, short fallback) {
            return bank().data(path, fallback);
        }

        @Override
        public Faction clanOf(Player who) {
            return MineClans.getInstance().getAPI().getFaction(who);
        }

        @Override
        public FactionPlayer factionPlayer(Player who) {
            return MineClans.getInstance().getAPI().getFactionPlayer(who.getUniqueId());
        }

        @Override
        public boolean mayWithdraw(Player who) {
            return RoleGate.allowed(who, "withdraw");
        }

        @Override
        public void send(Player who, String text) {
            ChatColors.sendMessage(who, text);
        }

        @Override
        public void playOpen(Player who) {
            MineClans.getInstance().getSounds().playMenuOpen(who);
        }

        @Override
        public void runForEntity(Player who, Runnable task) {
            MineClans.runForEntity(who, task);
        }

        @Override
        public void runForEntityLater(Player who, Runnable task, long delayTicks) {
            MineClans.runForEntityLater(who, task, delayTicks);
        }

        @Override
        public CompletableFuture<Double> vaultBalance(Player who) {
            // The Vault read hops to the server thread without blocking this region.
            Economy economy = MineClans.getInstance().getVaultEconomy();
            return EconomyThread.server().call(() -> economy.getBalance(who));
        }

        @Override
        public CompletableFuture<String> deposit(Player who, double amount) {
            return MineClans.getInstance().getAPI().depositAsync(who, amount)
                    .handle((result, failure) -> failure == null ? BankMoveFlow.depositKey(result) : "error");
        }

        @Override
        public CompletableFuture<String> withdraw(Player who, double amount) {
            return MineClans.getInstance().getAPI().withdrawAsync(who, amount)
                    .handle((result, failure) -> failure == null ? BankMoveFlow.withdrawKey(result) : "error");
        }
    }
}

/**
 * The deposit or withdraw screen. Percentage buttons move a share of the clan balance; the specific-amount button
 * arms a chat prompt. One move per player is in flight at a time, across every screen.
 */
class DepositWithdrawMenu extends Menu {
    /** Shared across menus: one deposit or withdraw in flight per player, however many screens were opened. */
    private static final BankClickGate BANK_GATE = new BankClickGate();

    private final Player player;
    private final EnteringType enteringType;
    private final PersonalBankMenu.Host host;

    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    DepositWithdrawMenu(Player player, EnteringType enteringType, Menu oldMenu, PersonalBankMenu.Host host) {
        super(host.label(player,
                enteringType == EnteringType.DEPOSIT ? "menus.deposit_withdraw.deposit.title"
                        : "menus.deposit_withdraw.withdraw.title"), 4);
        this.player = player;
        this.enteringType = enteringType;
        this.host = host;

        if (enteringType == EnteringType.DEPOSIT) {
            setDepositItems();
        } else {
            setWithdrawItems();
        }

        setItem(host.number("close-slot", 31),
                new MenuItem(host.material("back-material", "ARROW"), 1, (short) 0,
                        label("menus.personal_bank.back.name"),
                        label("menus.personal_bank.back.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        oldMenu.openInventory(player);
                    }
                });

        Material pane = host.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        setBackground(pane, host.data("border-data", (short) 7), " ");
        host.playOpen(player);
    }

    EnteringType enteringType() {
        return enteringType;
    }

    private void setDepositItems() {
        setItem(11, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.25"));
        setItem(13, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.50"));
        setItem(15, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.100"));

        setItem(29,
                new MenuItem(Material.PAPER, 1, (short) 0,
                        label("menus.deposit_withdraw.deposit.specific.name"),
                        label("menus.deposit_withdraw.deposit.specific.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        handleSpecificAmount();
                    }
                });
    }

    private void setWithdrawItems() {
        setItem(11, new PercentageItem(enteringType, "menus.deposit_withdraw.withdraw.percentages.25"));
        setItem(13, new PercentageItem(enteringType, "menus.deposit_withdraw.withdraw.percentages.50"));
        setItem(15, new PercentageItem(enteringType, "menus.deposit_withdraw.withdraw.percentages.100"));

        setItem(29,
                new MenuItem(Material.PAPER, 1, (short) 0,
                        label("menus.deposit_withdraw.withdraw.specific.name"),
                        label("menus.deposit_withdraw.withdraw.specific.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        handleSpecificAmount();
                    }
                });
    }

    private String label(String path) {
        return host.label(player, path);
    }

    private void handleSpecificAmount() {
        FactionPlayer factionPlayer = host.factionPlayer(player);

        player.closeInventory();
        if (factionPlayer == null) {
            host.send(player, host.message(player, "factions.bank.no_faction"));
            return;
        }
        if (enteringType == EnteringType.WITHDRAWAL && !host.mayWithdraw(player)) {
            host.send(player, ChatColor.RED + host.message(player, "factions.withdraw.no_permission"));
            return;
        }
        host.send(player, host.message(player, "factions.bank.type_amount"));

        // The notice fires only if this same prompt is still pending: a typed amount or a newer prompt
        // makes it stale, so it stays quiet.
        long token = factionPlayer.setEnteringAmount(enteringType);
        host.runForEntityLater(player, () -> {
            if (player.isOnline() && factionPlayer.expireEnteringAmount(token)) {
                host.send(player, host.message(player, "factions.bank.expired"));
            }
        }, 20 * 30);
    }

    private class PercentageItem extends MenuItem {
        private final EnteringType enteringType;
        private final int percentage;

        public PercentageItem(EnteringType enteringType, String path) {
            super(enteringType == EnteringType.DEPOSIT ? Material.CHEST : Material.HOPPER, 1, (short) 0,
                    label(path + ".name"),
                    label(path + ".lore"));
            this.enteringType = enteringType;
            this.percentage = Integer.parseInt(path.substring(path.lastIndexOf('.') + 1));
        }

        @Override
        public void onClick(Player player, int slot) {
            // Checks run at click time: clan, withdraw role (may have been revoked since the menu opened), in-flight.
            Faction faction = host.clanOf(player);
            boolean withdrawal = enteringType == EnteringType.WITHDRAWAL;
            BankClickPolicy.Verdict verdict = BankClickPolicy.check(faction != null, withdrawal,
                    !withdrawal || host.mayWithdraw(player),
                    BANK_GATE.isInFlight(player.getUniqueId()));
            switch (verdict) {
                case NO_FACTION:
                    host.send(player, host.message(player, "factions.bank.no_faction"));
                    player.closeInventory();
                    return;
                case NO_PERMISSION:
                    host.send(player, ChatColor.RED + host.message(player, "factions.withdraw.no_permission"));
                    return;
                case IN_FLIGHT:
                    return;
                default:
                    break;
            }
            // A second click that races in after the check is still refused; the slot is released when the move ends.
            if (!BANK_GATE.tryBegin(player.getUniqueId())) {
                return;
            }
            String direction = withdrawal ? "withdraw" : "deposit";
            try {
                if (withdrawal) {
                    double amount = faction.getBalance() * (percentage / 100.0);
                    start(player, amount, direction, () -> host.withdraw(player, amount));
                } else {
                    // The Vault balance read is asynchronous; the move starts only once it has arrived.
                    host.vaultBalance(player).whenComplete((balance, error) -> {
                        if (error != null || balance == null) {
                            finishMove(player, 0, direction, "error");
                            return;
                        }
                        double amount = balance * (percentage / 100.0);
                        start(player, amount, direction, () -> host.deposit(player, amount));
                    });
                }
            } catch (RuntimeException failure) {
                // A move that cannot even start must still release the slot, or the player is locked out of the bank.
                finishMove(player, 0, direction, "error");
            }
        }

        /** Starts one move; a synchronous failure is reported as an error and releases the slot. */
        private void start(Player player, double amount, String direction, Supplier<CompletableFuture<String>> move) {
            CompletableFuture<String> result;
            try {
                result = move.get();
            } catch (RuntimeException failure) {
                finishMove(player, amount, direction, "error");
                return;
            }
            result.whenComplete((key, failure) -> finishMove(player, amount, direction,
                    failure == null ? key : "error"));
        }

        /**
         * Sends the menu reply for a finished move, on the player's thread, and releases the in-flight slot. Only a
         * SUCCESS result says "success"; every other outcome sends its own refusal line.
         */
        private void finishMove(Player player, double amount, String direction, String key) {
            try {
                host.runForEntity(player, () -> {
                    if (key == null) {
                        return;
                    }
                    String path = "success".equals(key) ? "factions." + direction + ".success_menu"
                            : "factions." + direction + "." + key;
                    host.send(player, host.message(player, path)
                            .replace("%amount%", NumberUtil.formatBalance(amount))
                            .replace("%percentage%", String.valueOf(percentage)));
                });
            } finally {
                BANK_GATE.end(player.getUniqueId());
            }
        }
    }
}
