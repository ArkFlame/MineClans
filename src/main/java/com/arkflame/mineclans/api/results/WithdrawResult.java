package com.arkflame.mineclans.api.results;

public class WithdrawResult {
    private final WithdrawResultType resultType;
    private final double amountWithdrawn;

    public WithdrawResult(WithdrawResultType resultType, double amountWithdrawn) {
        this.resultType = resultType;
        this.amountWithdrawn = amountWithdrawn;
    }

    public WithdrawResultType getResultType() {
        return resultType;
    }

    public double getAmountWithdrawn() {
        return amountWithdrawn;
    }

    public enum WithdrawResultType {
        SUCCESS,
        NOT_IN_FACTION,
        NO_PERMISSION,
        INSUFFICIENT_FUNDS,
        ERROR,
        INVALID_AMOUNT,
        NO_VAULT, NO_ECONOMY,
        /** A listener cancelled the {@link com.arkflame.mineclans.api.events.BankTransactionEvent}. */
        CANCELLED,
        /** The clan is being disbanded; nothing was withdrawn. */
        CLAN_GONE,
        /**
         * The clan was debited, but the payment to the player threw, so the player may or may not have the money. The
         * debit is kept and staff reconcile it from the severe log. The player is told to contact staff.
         */
        UNCERTAIN
    }
}
