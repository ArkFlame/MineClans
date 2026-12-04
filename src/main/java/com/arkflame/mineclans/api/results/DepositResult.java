package com.arkflame.mineclans.api.results;

public class DepositResult {
    private final DepositResultType resultType;
    private final double amountDeposited;

    public DepositResult(DepositResultType resultType, double amountDeposited) {
        this.resultType = resultType;
        this.amountDeposited = amountDeposited;
    }

    public DepositResultType getResultType() {
        return resultType;
    }

    public double getAmountDeposited() {
        return amountDeposited;
    }

    public enum DepositResultType {
        SUCCESS,
        NOT_IN_FACTION,
        NO_PERMISSION,
        ERROR, 
        INVALID_AMOUNT,
        NO_VAULT, NO_ECONOMY, NO_MONEY,
        /** A listener cancelled the {@link com.arkflame.mineclans.api.events.BankTransactionEvent}. */
        CANCELLED,
        /** The clan is being disbanded; nothing was deposited. */
        CLAN_GONE,
        /**
         * The charge to the player threw, so the player may have been charged while the clan was not credited. Nothing
         * is rolled back; staff have the severe log line with the player, clan and amount.
         */
        UNCERTAIN
    }
}
