package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;

/**
 * Pure decisions behind the upgrade purchase and the refund payout, pulled out of {@link UpgradesService} so they run on
 * the host without a server. Nothing here touches Bukkit, the economy or the database: each method turns facts the
 * caller already read into a plan, and the caller carries the plan out on its own thread.
 */
final class UpgradePlanner {

    /** Where the balance that the payment chain checks comes from. */
    enum BalanceSource {
        /** A clan level point waives the price, so the balance is the tier price. */
        POINT,
        /** The clan bank balance. */
        BANK,
        /** The buyer's wallet balance. */
        WALLET,
        /** No account can pay: the flow receives a null balance and refuses the purchase. */
        UNKNOWN
    }

    /** Which path a pending refund takes when it is paid out. */
    enum RefundRoute {
        /** Deposit into the clan bank, then give the items back. */
        CLAN_BANK,
        /** No money to move: only the items are given back. */
        ITEMS_ONLY,
        /** Deposit into the buyer's wallet, then give the items back. */
        WALLET
    }

    private UpgradePlanner() {
    }

    /**
     * Picks the balance the payment chain checks. The order matches the original chain: a point first, then the bank,
     * then the wallet. The wallet is only read when the funds say so, so a missing wallet means an unknown balance.
     */
    static BalanceSource balanceSource(boolean paidWithPoint, boolean fromBank, boolean fromWallet, boolean hasWallet) {
        if (paidWithPoint) {
            return BalanceSource.POINT;
        }
        if (fromBank) {
            return BalanceSource.BANK;
        }
        if (fromWallet && hasWallet) {
            return BalanceSource.WALLET;
        }
        return BalanceSource.UNKNOWN;
    }

    /**
     * Routes one refund. A clan bank row with money goes to the bank unless the clan is disbanding (its balance is
     * deleted with it, so the wallet is paid instead). A refund with no money gives back items only.
     */
    static RefundRoute refundRoute(UpgradeRefund.Funds funds, double money, boolean clanDisbanding) {
        if (funds == UpgradeRefund.Funds.CLAN_BANK && money > 0 && !clanDisbanding) {
            return RefundRoute.CLAN_BANK;
        }
        if (money <= 0) {
            return RefundRoute.ITEMS_ONLY;
        }
        return RefundRoute.WALLET;
    }

    /**
     * Plans which stacks give up items for a purchase. {@code stackAmounts[slot]} is the stack size and
     * {@code owedAt(slot)} is how many items the allocation takes from it. A stack that gives nothing is skipped. A stack
     * that gives its whole amount is emptied; otherwise it keeps the leftover.
     */
    static List<SlotTake> itemTakes(int[] stackAmounts, IntUnaryOperator owedAt) {
        List<SlotTake> takes = new ArrayList<>();
        for (int slot = 0; slot < stackAmounts.length; slot++) {
            int owed = owedAt.applyAsInt(slot);
            if (owed <= 0) {
                continue;
            }
            int amount = stackAmounts[slot];
            boolean emptied = owed == amount;
            takes.add(new SlotTake(slot, owed, emptied ? 0 : amount - owed, emptied));
        }
        return takes;
    }

    /** One stack's share of a purchase: how many items leave it, and how many stay behind. */
    static final class SlotTake {
        final int slot;
        final int removed;
        final int leftover;
        final boolean emptied;

        SlotTake(int slot, int removed, int leftover, boolean emptied) {
            this.slot = slot;
            this.removed = removed;
            this.leftover = leftover;
            this.emptied = emptied;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof SlotTake)) {
                return false;
            }
            SlotTake that = (SlotTake) other;
            return slot == that.slot && removed == that.removed && leftover == that.leftover
                    && emptied == that.emptied;
        }

        @Override
        public int hashCode() {
            return Objects.hash(slot, removed, leftover, emptied);
        }

        @Override
        public String toString() {
            return "SlotTake[slot=" + slot + ", removed=" + removed + ", leftover=" + leftover + ", emptied=" + emptied + "]";
        }
    }
}
