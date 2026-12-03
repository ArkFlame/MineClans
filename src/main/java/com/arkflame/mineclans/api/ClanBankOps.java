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
import com.arkflame.mineclans.enums.Rank;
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
        if (!Double.isFinite(amount) || amount <= 0) {
            return new WithdrawResult(WithdrawResultType.INVALID_AMOUNT, 0); // Invalid amount
        }

        if (!MineClans.getInstance().isVaultHooked()) {
            return new WithdrawResult(WithdrawResultType.NO_ECONOMY, 0); // Vault not hooked
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new WithdrawResult(WithdrawResultType.NOT_IN_FACTION, 0); // Player is not in a faction
        }

        Faction faction = factionPlayer.getFaction();
        Rank playerRank = factionPlayer.getRank();
        if (MineClans.getInstance().getDisbandTombstones().isDisbanded(faction.getId())) {
            return new WithdrawResult(WithdrawResultType.CLAN_GONE, 0);
        }

        // Check if player rank is above a certain rank
        if (playerRank.isLowerThan(Rank.COLEADER)) {
            return new WithdrawResult(WithdrawResultType.NO_PERMISSION, 0); // Player doesn't have sufficient permission
        }

        // Check if there's enough balance in the faction
        double factionBalance = faction.getBalance();
        if (factionBalance < amount) {
            return new WithdrawResult(WithdrawResultType.INSUFFICIENT_FUNDS, factionBalance); // Not enough balance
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
        if (!Double.isFinite(amount) || amount <= 0) {
            return new DepositResult(DepositResultType.INVALID_AMOUNT, 0); // Invalid amount
        }

        if (!MineClans.getInstance().isVaultHooked()) {
            return new DepositResult(DepositResultType.NO_ECONOMY, 0); // Vault not hooked
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        FactionPlayer factionPlayer = ctx.getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new DepositResult(DepositResultType.NOT_IN_FACTION, 0); // Player is not in a faction
        }

        Faction faction = factionPlayer.getFaction();
        Rank playerRank = factionPlayer.getRank();
        if (MineClans.getInstance().getDisbandTombstones().isDisbanded(faction.getId())) {
            return new DepositResult(DepositResultType.CLAN_GONE, 0);
        }

        if (playerRank.isLowerThan(Rank.RECRUIT)) {
            return new DepositResult(DepositResultType.NO_PERMISSION, 0); // Player doesn't have sufficient permission
        }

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
            economy.depositPlayer(player, amount);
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
