package com.arkflame.mineclans.api;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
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
import net.milkbowl.vault.economy.EconomyResponse;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanBankOps {
    private final ApiContext ctx;
    private final BankEconomy economy;
    private final Supplier<Logger> logger;

    ClanBankOps(ApiContext ctx) {
        this(ctx, BankEconomy.vault(), () -> MineClans.getInstance().getLogger());
    }

    ClanBankOps(ApiContext ctx, BankEconomy economy, Supplier<Logger> logger) {
        this.ctx = ctx;
        this.economy = economy;
        this.logger = logger;
    }

    /** A Vault response counts as success only when it exists and says SUCCESS; a null response is a failure. */
    static boolean succeeded(EconomyResponse response) {
        return response != null && response.type == EconomyResponse.ResponseType.SUCCESS;
    }

    /**
     * The player's deposit could not be stored in the clan, so the money is returned to them. When that refund fails
     * too, the player has lost the money, and it is logged at severe level with the player, amount and clan.
     */
    void refundFailedDeposit(Player player, double amount, String clanName) {
        if (!depositOrFalse(player, amount)) {
            logger.get().log(Level.SEVERE, ClanBankRules.failedRefundMessage(player.getName(), amount, clanName));
        }
    }

    /**
     * A deposit that throws counts as a failed deposit. Without this, a throw from the economy after the clan was
     * debited would skip the rollback (withdraw) or the severe refund log (refund), and the money would vanish.
     */
    boolean depositOrFalse(Player player, double amount) {
        try {
            return economy.deposit(player, amount);
        } catch (RuntimeException error) {
            logger.get().log(Level.WARNING, "MineClans bank deposit threw an exception; treating it as failed", error);
            return false;
        }
    }

    /** What the Vault payment to the player did, after the clan was already debited. */
    enum PayOutcome {
        /** Vault reported success. */
        PAID,
        /** Vault reported failure: the player has nothing, so the debit is rolled back. */
        REFUSED,
        /** Vault threw. It may have credited the player before it failed, so the debit is kept. */
        UNKNOWN
    }

    /** Pays the player for a withdrawal. A throw is {@link PayOutcome#UNKNOWN}, logged at severe for staff. */
    PayOutcome payWithdrawal(Player player, double amount, String clanName) {
        try {
            return economy.deposit(player, amount) ? PayOutcome.PAID : PayOutcome.REFUSED;
        } catch (RuntimeException error) {
            logger.get().log(Level.SEVERE,
                    ClanBankRules.uncertainWithdrawMessage(player.getName(), amount, clanName), error);
            return PayOutcome.UNKNOWN;
        }
    }

    /** Only a refused payment is rolled back. An uncertain one keeps the debit, so the money cannot be duplicated. */
    static boolean rollsBack(PayOutcome outcome) {
        return outcome == PayOutcome.REFUSED;
    }

    static WithdrawResultType resultAfterPayment(PayOutcome outcome) {
        switch (outcome) {
            case PAID: return WithdrawResultType.SUCCESS;
            case REFUSED: return WithdrawResultType.ERROR;
            default: return WithdrawResultType.UNCERTAIN;
        }
    }

    /**
     * Stores a deposit in the clan after the player was charged. A false return or a throw means the clan did not
     * take the money, so the player is refunded. A throw is also logged at severe level, once, before the refund.
     */
    boolean storeDeposit(Player player, double amount, String clanName, BooleanSupplier store) {
        boolean stored;
        try {
            stored = store.getAsBoolean();
        } catch (RuntimeException error) {
            logger.get().log(Level.SEVERE, "MineClans clan deposit threw after the player was charged; refunding: "
                    + "player=" + player.getName() + " amount=" + amount + " clan=" + clanName, error);
            refundFailedDeposit(player, amount, clanName);
            return false;
        }
        if (!stored) {
            refundFailedDeposit(player, amount, clanName);
        }
        return stored;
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
        PayOutcome paid = payWithdrawal(player, amount, faction.getName());
        if (rollsBack(paid)) {
            ctx.factionManager.deposit(faction.getId(), amount);
            return new WithdrawResult(WithdrawResultType.ERROR, 0);
        }
        // Save to database. An uncertain payment keeps the debit here too: the clan did lose the money.
        ctx.factionManager.saveFactionToDatabase(faction);
        recordBankEntry(faction, player, "withdraw", amount);
        AuditLogFeature.recordBankWithdraw(faction, player.getName(), amount);
        ctx.redisProvider.withdraw(faction.getId(), amount);
        WithdrawResultType type = resultAfterPayment(paid);
        return new WithdrawResult(type, type == WithdrawResultType.SUCCESS ? amount : 0);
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

        if (!economy.has(player, amount)) {
            return new DepositResult(DepositResultType.NO_MONEY, 0); // Player doesn't have sufficient permission
        }

        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.DEPOSIT, amount))) {
            return new DepositResult(DepositResultType.CANCELLED, 0);
        }

        // Assuming your FactionManager class has a method to deposit currency
        boolean withdrawn = economy.withdraw(player, amount);
        if (!withdrawn)
            return new DepositResult(DepositResultType.ERROR, 0);
        UUID clanId = faction.getId();
        boolean deposited = storeDeposit(player, amount, faction.getName(),
                () -> ctx.factionManager.deposit(clanId, amount));
        if (!deposited) {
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


    /**
     * Non-blocking {@link #withdraw}: the bank call runs on the database lane, so the caller never waits for the server
     * thread. Safe from any thread.
     */
    java.util.concurrent.CompletableFuture<WithdrawResult> withdrawAsync(Player player, double amount) {
        return offload(lane(), () -> withdraw(player, amount));
    }

    /** Non-blocking {@link #deposit}: runs on the database lane. Safe from any thread. */
    java.util.concurrent.CompletableFuture<DepositResult> depositAsync(Player player, double amount) {
        return offload(lane(), () -> deposit(player, amount));
    }

    private static com.arkflame.mineclans.providers.DatabaseExecutor lane() {
        MineClans plugin = MineClans.getInstance();
        return plugin == null ? null : plugin.getDatabaseExecutor();
    }

    /**
     * Runs a blocking bank call on the database lane and returns its future. A missing or stopped lane completes the
     * future exceptionally. The caller is never blocked either way.
     */
    static <T> java.util.concurrent.CompletableFuture<T> offload(
            com.arkflame.mineclans.providers.DatabaseExecutor lane, java.util.function.Supplier<T> work) {
        if (lane == null) {
            return failed(new IllegalStateException("MineClans is not running"));
        }
        try {
            return lane.supply(work::get);
        } catch (java.util.concurrent.RejectedExecutionException refused) {
            return failed(refused);
        }
    }

    private static <T> java.util.concurrent.CompletableFuture<T> failed(RuntimeException error) {
        java.util.concurrent.CompletableFuture<T> future = new java.util.concurrent.CompletableFuture<>();
        future.completeExceptionally(error);
        return future;
    }
}
