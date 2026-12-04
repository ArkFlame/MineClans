package com.arkflame.mineclans.api;

import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.enums.Rank;

/**
 * Pure gate checks for clan bank withdraw and deposit, in the order {@link ClanBankOps} applies them.
 * Each method returns the first failing result type, or null when the step may proceed. Callers
 * supply plain values, so the rules are testable without a server or Vault.
 */
final class ClanBankRules {

    /** Lowest rank allowed to withdraw from the clan bank. */
    static final Rank WITHDRAW_MIN_RANK = Rank.COLEADER;
    /** Lowest rank allowed to deposit into the clan bank. */
    static final Rank DEPOSIT_MIN_RANK = Rank.RECRUIT;

    private ClanBankRules() {
    }

    static boolean isValidAmount(double amount) {
        return Double.isFinite(amount) && amount > 0;
    }

    /**
     * @return the failing result type, or null when the withdrawal may proceed to the balance check
     */
    static WithdrawResultType checkWithdraw(double amount, boolean vaultHooked, boolean inFaction,
            boolean disbanded, Rank rank) {
        if (!isValidAmount(amount)) {
            return WithdrawResultType.INVALID_AMOUNT;
        }
        if (!vaultHooked) {
            return WithdrawResultType.NO_ECONOMY;
        }
        if (!inFaction) {
            return WithdrawResultType.NOT_IN_FACTION;
        }
        if (disbanded) {
            return WithdrawResultType.CLAN_GONE;
        }
        if (rank.isLowerThan(WITHDRAW_MIN_RANK)) {
            return WithdrawResultType.NO_PERMISSION;
        }
        return null;
    }

    /** Balance check that follows {@link #checkWithdraw}: a withdrawal above the balance is refused. */
    static boolean hasFundsFor(double balance, double amount) {
        return balance >= amount;
    }

    /**
     * Refuses an amount that would leave the clan balance unchanged (absorbed by floating point) before any
     * player money moves. Runs after the gates and before the player's funds are charged.
     *
     * @return {@link WithdrawResultType#INVALID_AMOUNT} when the balance would not change, else null
     */
    static WithdrawResultType checkWithdrawMovesBalance(double balance, double amount) {
        return com.arkflame.mineclans.managers.FactionManager.wouldChangeBalance(balance, amount, false)
                ? null : WithdrawResultType.INVALID_AMOUNT;
    }

    /** Deposit counterpart of {@link #checkWithdrawMovesBalance}. */
    static DepositResultType checkDepositMovesBalance(double balance, double amount) {
        return com.arkflame.mineclans.managers.FactionManager.wouldChangeBalance(balance, amount, true)
                ? null : DepositResultType.INVALID_AMOUNT;
    }

    /** SEVERE log line for a player who was charged for a clan deposit that failed and was not refunded. */
    /** Severe log line for a withdrawal whose payment threw after the clan was debited. Staff reconcile from it. */
    static String uncertainWithdrawMessage(String playerName, double amount, String clanName) {
        return "MineClans withdrawal payment threw after the clan was debited, and the debit was NOT rolled back so "
                + "money is not duplicated. Reconcile: player=" + playerName + " amount=" + amount + " clan=" + clanName
                + ". Check whether the player received the money.";
    }

    static String uncertainDepositMessage(String playerName, double amount, String clanName) {
        return "MineClans deposit charge threw before the clan was credited, so the player may have paid with nothing "
                + "credited: player=" + playerName + " amount=" + amount + " clan=" + clanName
                + ". Reconcile: check the player's balance and credit the clan if the money was taken.";
    }

    static String failedRefundMessage(String playerName, double amount, String clanName) {
        return "MineClans clan deposit failed after the player was charged, and the refund also failed: player="
                + playerName + " amount=" + amount + " clan=" + clanName
                + ". Refund this player manually.";
    }

    /**
     * @return the failing result type, or null when the deposit may proceed to the player's funds check
     */
    static DepositResultType checkDeposit(double amount, boolean vaultHooked, boolean inFaction,
            boolean disbanded, Rank rank) {
        if (!isValidAmount(amount)) {
            return DepositResultType.INVALID_AMOUNT;
        }
        if (!vaultHooked) {
            return DepositResultType.NO_ECONOMY;
        }
        if (!inFaction) {
            return DepositResultType.NOT_IN_FACTION;
        }
        if (disbanded) {
            return DepositResultType.CLAN_GONE;
        }
        if (rank.isLowerThan(DEPOSIT_MIN_RANK)) {
            return DepositResultType.NO_PERMISSION;
        }
        return null;
    }
}
