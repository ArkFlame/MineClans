package com.arkflame.mineclans.menus;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.BankClickGate;
import com.arkflame.mineclans.services.BankClickPolicy;
import com.arkflame.mineclans.services.BankMoveFlow;
import com.arkflame.mineclans.services.RoleGate;
import com.arkflame.mineclans.utils.NumberUtil;

import net.milkbowl.vault.economy.Economy;

public class PersonalBankMenu extends Menu {
    private final Player player;
    private final MenuConfig config;

    public PersonalBankMenu(Player player) {
        super(getTitle(player, "menus.personal_bank.title"),
                MenuConfig.load(MineClans.getInstance(), "bank").rows(4));
        this.player = player;
        this.config = MenuConfig.load(MineClans.getInstance(), "bank");
        Menu menu = this;
        border();
        // Setting the Deposit and Withdraw buttons
        setItem(config.number("deposit-slot", 11),
                new MenuItem(config.material("deposit-material", "CHEST"), 1, (short) 0,
                        getConfigString("menus.personal_bank.deposit.name"),
                        getConfigString("menus.personal_bank.deposit.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        new DepositWithdrawMenu(player, EnteringType.DEPOSIT, menu).openInventory(player);
                    }
                });

        setItem(config.number("balance-slot", 13),
                new MenuItem(config.material("balance-material", "GOLD_INGOT"), 1, (short) 0,
                        getConfigString("menus.personal_bank.balance.name"), balanceLore()));

        setItem(config.number("withdraw-slot", 15),
                new MenuItem(config.material("withdraw-material", "HOPPER"), 1, (short) 0,
                        getConfigString("menus.personal_bank.withdraw.name"),
                        getConfigString("menus.personal_bank.withdraw.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        new DepositWithdrawMenu(player, EnteringType.WITHDRAWAL, menu).openInventory(player);
                    }
                });

        // Set the close button
        setItem(config.number("close-slot", 31),
                new MenuItem(config.material("close-material", "BARRIER"), 1, (short) 0,
                        getConfigString("menus.personal_bank.close.name"),
                        getConfigString("menus.personal_bank.close.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        player.closeInventory();
                    }
                });

        MineClans.getInstance().getSounds().playMenuOpen(player);
    }

    /** Only a plain click opens a deposit or withdraw screen; the other click types are cancelled and ignored. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    private void border() {
        Material pane = config.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        setBackground(pane, config.data("border-data", (short) 7), " ");
    }

    private java.util.List<String> balanceLore() {
        java.util.List<String> lore = new java.util.ArrayList<>();
        lore.add(getConfigString("menus.personal_bank.balance.lore"));
        Faction faction = MineClans.getInstance().getAPI().getFaction(player);
        lore.add(getConfigString("menus.personal_bank.balance.value")
                .replace("%balance%", NumberUtil.formatBalance(faction == null ? 0 : faction.getBalance())));
        return lore;
    }

    private String getConfigString(String path) {
        return MineClans.getInstance().getMessages(player).getString(path);
    }

    /** Menu titles come only from the message catalogs; no English literal fallback lives in code. */
    static String getTitle(Player player, String path) {
        return MineClans.getInstance().getMessages(player).getString(path);
    }
}

class DepositWithdrawMenu extends Menu {
    /** Shared across menus: one deposit or withdraw in flight per player, however many screens were opened. */
    private static final BankClickGate BANK_GATE = new BankClickGate();

    private final Player player;
    private final EnteringType enteringType;
    private final MenuConfig config;

    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    public DepositWithdrawMenu(Player player, EnteringType enteringType, Menu oldMenu) {
        super(PersonalBankMenu.getTitle(player,
                enteringType == EnteringType.DEPOSIT ? "menus.deposit_withdraw.deposit.title"
                        : "menus.deposit_withdraw.withdraw.title"), 4);
        this.player = player;
        this.enteringType = enteringType;
        this.config = MenuConfig.load(MineClans.getInstance(), "bank");

        if (enteringType == EnteringType.DEPOSIT) {
            setDepositItems();
        } else {
            setWithdrawItems();
        }

        setItem(config.number("close-slot", 31),
                new MenuItem(config.material("back-material", "ARROW"), 1, (short) 0,
                        getConfigString("menus.personal_bank.back.name"),
                        getConfigString("menus.personal_bank.back.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        oldMenu.openInventory(player);
                    }
                });

        Material pane = config.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        setBackground(pane, config.data("border-data", (short) 7), " ");
        MineClans.getInstance().getSounds().playMenuOpen(player);
    }

    private void setDepositItems() {
        setItem(11, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.25"));
        setItem(13, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.50"));
        setItem(15, new PercentageItem(enteringType, "menus.deposit_withdraw.deposit.percentages.100"));

        setItem(29,
                new MenuItem(Material.PAPER, 1, (short) 0,
                        getConfigString("menus.deposit_withdraw.deposit.specific.name"),
                        getConfigString("menus.deposit_withdraw.deposit.specific.lore")) {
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
                        getConfigString("menus.deposit_withdraw.withdraw.specific.name"),
                        getConfigString("menus.deposit_withdraw.withdraw.specific.lore")) {
                    @Override
                    public void onClick(Player player, int slot) {
                        handleSpecificAmount();
                    }
                });
    }

    private String getConfigString(String path) {
        return MineClans.getInstance().getMessages(player).getString(path);
    }

    private void handleSpecificAmount() {
        FactionPlayer factionPlayer = MineClans.getInstance().getAPI().getFactionPlayer(player.getUniqueId());

        player.closeInventory();
        if (factionPlayer == null) {
            ChatColors.sendMessage(player,
                    MineClans.getInstance().getMessages(player).getText("factions.bank.no_faction"));
            return;
        }
        if (enteringType == EnteringType.WITHDRAWAL && !RoleGate.allowed(player, "withdraw")) {
            ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player)
                    .getText("factions.withdraw.no_permission"));
            return;
        }
        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.bank.type_amount"));

        // The notice fires only if this same prompt is still pending: a typed amount or a newer prompt
        // makes it stale, so it stays quiet.
        long token = factionPlayer.setEnteringAmount(enteringType);
        MineClans.runForEntityLater(player, () -> {
            if (player.isOnline() && factionPlayer.expireEnteringAmount(token)) {
                ChatColors.sendMessage(player,
                        MineClans.getInstance().getMessages(player).getText("factions.bank.expired"));
            }
        }, 20 * 30);
    }

    private class PercentageItem extends MenuItem {
        private final EnteringType enteringType;
        private final int percentage;

        public PercentageItem(EnteringType enteringType, String path) {
            super(enteringType == EnteringType.DEPOSIT ? Material.CHEST : Material.HOPPER, 1, (short) 0,
                    getConfigString(path + ".name"),
                    getConfigString(path + ".lore"));
            this.enteringType = enteringType;
            this.percentage = Integer.parseInt(path.substring(path.lastIndexOf('.') + 1));
        }

        @Override
        public void onClick(Player player, int slot) {
            // Checks run at click time: clan, withdraw role (may have been revoked since the menu opened), in-flight.
            Faction faction = MineClans.getInstance().getAPI().getFaction(player);
            boolean withdrawal = enteringType == EnteringType.WITHDRAWAL;
            BankClickPolicy.Verdict verdict = BankClickPolicy.check(faction != null, withdrawal,
                    !withdrawal || RoleGate.allowed(player, "withdraw"),
                    BANK_GATE.isInFlight(player.getUniqueId()));
            switch (verdict) {
                case NO_FACTION:
                    ChatColors.sendMessage(player,
                            MineClans.getInstance().getMessages(player).getText("factions.bank.no_faction"));
                    return;
                case NO_PERMISSION:
                    ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player)
                            .getText("factions.withdraw.no_permission"));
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
            if (enteringType == EnteringType.DEPOSIT) {
                // Vault balance read hops to the server thread without blocking this region. The clan bank call
                // blocks on the server thread, so it runs on an async thread; the message returns to the region.
                Economy economy = MineClans.getInstance().getVaultEconomy();
                EconomyThread.server().call(() -> economy.getBalance(player)).whenComplete((balance, error) -> {
                    if (error != null || balance == null) {
                        BANK_GATE.end(player.getUniqueId());
                        return;
                    }
                    double amount = balance * (percentage / 100.0);
                    MineClans.getInstance().getAPI().depositAsync(player, amount)
                            .whenComplete((result, failure) -> finishMove(player, amount, "deposit",
                                    failure == null ? BankMoveFlow.depositKey(result) : "error"));
                });
            } else {
                double balance = faction.getBalance();
                double amount = balance * (percentage / 100.0);
                MineClans.getInstance().getAPI().withdrawAsync(player, amount)
                        .whenComplete((result, failure) -> finishMove(player, amount, "withdraw",
                                failure == null ? BankMoveFlow.withdrawKey(result) : "error"));
            }
        }

        /**
         * Sends the menu reply for a finished move, on the player's thread, and releases the in-flight slot. Only a
         * SUCCESS result says "success"; every other outcome sends its own refusal line.
         */
        private void finishMove(Player player, double amount, String direction, String key) {
            try {
                MineClans.runForEntity(player, () -> {
                    if (key == null) {
                        return;
                    }
                    String path = "success".equals(key) ? "factions." + direction + ".success_menu"
                            : "factions." + direction + "." + key;
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(path)
                            .replace("%amount%", NumberUtil.formatBalance(amount))
                            .replace("%percentage%", String.valueOf(percentage)));
                });
            } finally {
                BANK_GATE.end(player.getUniqueId());
            }
        }
    }
}
