package com.arkflame.mineclans.api;

import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.services.QuestService;
import com.arkflame.mineclans.api.events.BankTransactionEvent;
import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.WithdrawResult;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanBankOps {
    private final ApiContext ctx;

    ClanBankOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    WithdrawResult withdraw(Player player, double amount) {
        // Gate order lives in ClanBankRules: amount, Vault, membership, disband, rank.
        FactionPlayer factionPlayer = null;
        Faction faction = null;
        boolean vaultHooked = MineClans.getInstance().isVaultHooked();
        if (ClanBankRules.isValidAmount(amount) && vaultHooked) {
            factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
            faction = factionPlayer == null ? null : factionPlayer.getFaction();
        }
        boolean inFaction = faction != null;
        boolean disbanded = inFaction && MineClans.getInstance().getDisbandTombstones().isDisbanded(faction.getId());
        WithdrawResultType blocked = ClanBankRules.checkWithdraw(amount, vaultHooked, inFaction, disbanded,
                inFaction ? factionPlayer.getRank() : null);
        if (blocked != null) {
            return new WithdrawResult(blocked, 0);
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        // Check if there's enough balance in the faction
        double factionBalance = faction.getBalance();
        if (!ClanBankRules.hasFundsFor(factionBalance, amount)) {
            return new WithdrawResult(WithdrawResultType.INSUFFICIENT_FUNDS, factionBalance); // Not enough balance
        }
        WithdrawResultType unchanged = ClanBankRules.checkWithdrawMovesBalance(factionBalance, amount);
        if (unchanged != null) {
            return new WithdrawResult(unchanged, 0);
        }

        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.WITHDRAW, amount))) {
            return new WithdrawResult(WithdrawResultType.CANCELLED, 0);
        }

        // Assuming your FactionManager class has a method to withdraw currency
        boolean withdrawn = ctx.factionManager.withdraw(faction.getId(), amount);
        if (!withdrawn)
            return new WithdrawResult(WithdrawResultType.ERROR, 0);
        boolean deposited = economy.depositPlayer(player, amount).type == EconomyResponse.ResponseType.SUCCESS;
        if (!deposited) {
            ctx.factionManager.deposit(faction.getId(), amount);
            return new WithdrawResult(WithdrawResultType.ERROR, 0);
        }
        // Save to database
        ctx.factionManager.saveFactionToDatabase(faction);
        recordBankEntry(faction, player, "withdraw", amount);
        AuditLogFeature.recordBankWithdraw(faction, player.getName(), amount);
        ctx.redisProvider.withdraw(faction.getId(), amount);
        return new WithdrawResult(WithdrawResultType.SUCCESS, amount); // Withdrawal successful
    }

    /** Appends one bank history row on the database thread. No-op when banklog is disabled. */
    private void recordBankEntry(Faction faction, Player player, String action, double amount) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getConfigService() == null
                || !plugin.getConfigService().isEnabled("banklog")) {
            return;
        }
        UUID factionId = faction.getId();
        UUID playerId = player.getUniqueId();
        String playerName = player.getName();
        long now = System.currentTimeMillis();
        // Bank history is a clan write: skip it once the clan is disbanding so it cannot outlive the clan.
        plugin.getDatabaseExecutor().run(() -> plugin.getDisbandTombstones().writeIfLive(factionId,
                () -> plugin.getDatabaseProvider().getBankLogDAO()
                        .insert(factionId, playerId, playerName, action, amount, now)))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "MineClans could not record a bank entry", error);
                    return null;
                });
    }

    DepositResult deposit(Player player, double amount) {
        // Gate order lives in ClanBankRules: amount, Vault, membership, disband, rank.
        FactionPlayer factionPlayer = null;
        Faction faction = null;
        boolean vaultHooked = MineClans.getInstance().isVaultHooked();
        if (ClanBankRules.isValidAmount(amount) && vaultHooked) {
            factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
            faction = factionPlayer == null ? null : factionPlayer.getFaction();
        }
        boolean inFaction = faction != null;
        boolean disbanded = inFaction && MineClans.getInstance().getDisbandTombstones().isDisbanded(faction.getId());
        DepositResultType blocked = ClanBankRules.checkDeposit(amount, vaultHooked, inFaction, disbanded,
                inFaction ? factionPlayer.getRank() : null);
        if (blocked != null) {
            return new DepositResult(blocked, 0);
        }

        // Refuse before any money moves: an amount the clan balance cannot absorb would charge and refund.
        DepositResultType unchanged = ClanBankRules.checkDepositMovesBalance(faction.getBalance(), amount);
        if (unchanged != null) {
            return new DepositResult(unchanged, 0);
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        if (!economy.has(player, amount)) {
            return new DepositResult(DepositResultType.NO_MONEY, 0); // Player doesn't have sufficient permission
        }

        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.DEPOSIT, amount))) {
            return new DepositResult(DepositResultType.CANCELLED, 0);
        }

        // Assuming your FactionManager class has a method to deposit currency
        boolean withdrawn = economy.withdrawPlayer(player, amount).type == EconomyResponse.ResponseType.SUCCESS;
        if (!withdrawn)
            return new DepositResult(DepositResultType.ERROR, 0);
        boolean deposited = ctx.factionManager.deposit(faction.getId(), amount);
        if (!deposited) {
            EconomyResponse refund = economy.depositPlayer(player, amount);
            if (refund == null || refund.type != EconomyResponse.ResponseType.SUCCESS) {
                MineClans.getInstance().getLogger().log(Level.SEVERE,
                        ClanBankRules.failedRefundMessage(player.getName(), amount, faction.getName()));
            }
            return new DepositResult(DepositResultType.ERROR, 0);
        }
        // Save to database
        ctx.factionManager.saveFactionToDatabase(faction);
        recordBankEntry(faction, player, "deposit", amount);
        ctx.redisProvider.deposit(faction.getId(), amount);
        QuestService quests = MineClans.getInstance().getQuestService();
        if (quests != null) {
            quests.addProgress(faction, "deposit-money", (int) Math.min(Integer.MAX_VALUE, Math.floor(amount)));
        }
        return new DepositResult(DepositResultType.SUCCESS, amount); // Deposit successful
    }

}
