package com.arkflame.mineclans.services;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Non-blocking payment chain for one upgrade purchase. Nothing in here waits.
 * <p>
 * The chain is: balance (economy thread, then back to the buyer) -> requirements and bank charge (buyer thread) ->
 * wallet withdraw (economy thread, then back to the buyer) -> item removal (buyer thread) -> tier advance (database
 * thread) -> settle (any thread; the steps hop to the buyer themselves when they need it).
 * <p>
 * Guarantees, tested in {@code UpgradePurchaseFlowTest}:
 * <ul>
 * <li>the clan gate ({@link Steps#release()}) is released exactly once, on every path, including exceptions;</li>
 * <li>money taken is refunded exactly once: immediately when the advance was refused before it ran, or by a stored
 * refund row when the save failed or the hop back to the buyer was refused;</li>
 * <li>a purchase whose tier advance was saved is never refunded, even if a later announcement throws.</li>
 * </ul>
 */
final class UpgradePurchaseFlow {

    /** Wallet calls. Each returns at once; the future completes on the economy (server) thread. */
    interface Wallet {
        CompletableFuture<Double> balance();

        CompletableFuture<Boolean> withdraw(double amount);

        CompletableFuture<Boolean> deposit(double amount);
    }

    /** Runs a task on the buyer's own thread (region, entity or main). Must not block. */
    interface Buyer {
        void run(Runnable task);
    }

    /** The per-step work. The flow decides the order; an implementation does the work and its own thread hops. */
    interface Steps {
        /** Checks the requirements with the balance read. On false the step has already told the buyer why. */
        boolean check(Double balance);

        /**
         * Moves the tier's money out of the clan bank. Completes false when refused; nothing moved then. The event
         * dispatch is non-blocking, so the future completes on the primary thread and the flow hops back to the buyer.
         */
        CompletableFuture<Boolean> chargeBank();

        /** Puts back money a bank charge took. */
        void returnBank();

        /** Removes the item cost from the buyer's inventory. Throws when the items changed meanwhile. */
        void takeItems();

        /** Gives back the items this purchase removed. Buyer thread. */
        void giveItems();

        /** Starts the tier advance on the database thread. Throws when the executor refuses the task. */
        CompletableFuture<Boolean> advance();

        /** Stores a refund row for delivery at the buyer's next join. {@code amount} is 0 when no money moved. */
        void storeRefund(boolean fromBank, double amount);

        /** A requirement or the wallet refused the charge: tells the buyer and refreshes the menu. */
        void declined();

        /** The advance was saved: announces the upgrade. */
        void succeeded();

        /** The advance did not save and the refund was stored: tells the buyer. */
        void notSaved();

        /** Logs a payment failure. */
        void failed(Throwable error);

        /** Releases the clan's in-flight gate. Called exactly once per purchase. */
        void release();
    }

    private final Wallet wallet;
    private final Buyer buyer;
    private final Steps steps;
    private final double money;
    private final AtomicBoolean released = new AtomicBoolean();
    private final AtomicBoolean refunded = new AtomicBoolean();
    private volatile boolean fromBank;
    private volatile boolean fromWallet;
    private volatile boolean bankCharged;
    private volatile boolean walletCharged;
    private volatile boolean saved;

    /**
     * @param wallet the buyer's wallet, or null when no wallet can pay
     * @param buyer runs work on the buyer's thread
     * @param steps the per-step work
     * @param money the tier's money price
     */
    UpgradePurchaseFlow(Wallet wallet, Buyer buyer, Steps steps, double money) {
        this.wallet = wallet;
        this.buyer = buyer;
        this.steps = steps;
        this.money = money;
    }

    /**
     * Starts the chain. {@code balance} is the price-source balance (null when nothing can be read). Returns at once.
     */
    void start(CompletableFuture<Double> balance, boolean payFromBank, boolean payFromWallet) {
        this.fromBank = payFromBank;
        this.fromWallet = payFromWallet;
        balance.whenComplete((value, error) -> hop(() -> {
            if (error != null) {
                failed(error);
                return;
            }
            afterBalance(value);
        }));
    }

    private void afterBalance(Double balance) {
        if (!steps.check(balance)) {
            release();
            return;
        }
        if (fromBank) {
            steps.chargeBank().whenComplete((ok, error) -> hop(() -> afterBank(ok, error)));
            return;
        }
        withdrawOrCharge();
    }

    private void afterBank(Boolean ok, Throwable error) {
        if (error != null) {
            failed(error);
            return;
        }
        if (!Boolean.TRUE.equals(ok)) {
            release();
            steps.declined();
            return;
        }
        bankCharged = true;
        withdrawOrCharge();
    }

    private void withdrawOrCharge() {
        if (fromWallet) {
            wallet.withdraw(money).whenComplete((ok, error) -> hop(() -> afterWithdraw(ok, error)));
            return;
        }
        afterCharge();
    }

    private void afterWithdraw(Boolean ok, Throwable error) {
        if (error != null) {
            failed(error);
            return;
        }
        if (!Boolean.TRUE.equals(ok)) {
            release();
            steps.declined();
            return;
        }
        walletCharged = true;
        afterCharge();
    }

    private void afterCharge() {
        steps.takeItems();
        CompletableFuture<Boolean> write;
        try {
            write = steps.advance();
        } catch (RejectedExecutionException rejected) {
            failed(rejected);
            return;
        }
        write.whenComplete((applied, error) -> settle(applied, error));
    }

    private void settle(Boolean applied, Throwable error) {
        release();
        if (Boolean.TRUE.equals(applied)) {
            saved = true;
            steps.succeeded();
            return;
        }
        if (error != null) {
            steps.failed(error);
        }
        storeOnce();
    }

    /** A failure on the buyer's thread before the advance was saved: refund now. */
    private void failed(Throwable error) {
        if (saved) {
            steps.failed(error);
            return;
        }
        release();
        steps.failed(error);
        if (!refunded.compareAndSet(false, true)) {
            return;
        }
        if (bankCharged) {
            steps.returnBank();
        }
        if (walletCharged) {
            wallet.deposit(money).whenComplete((ok, paid) -> {
                if (paid != null || !Boolean.TRUE.equals(ok)) {
                    steps.failed(new IllegalStateException("could not refund " + money + " to the buyer", paid));
                }
            });
        }
        steps.giveItems();
    }

    /** Stores the refund for later delivery (exactly once). Used when the save failed or the buyer hop was refused. */
    private void storeOnce() {
        if (!refunded.compareAndSet(false, true)) {
            return;
        }
        boolean moneyCharged = bankCharged || walletCharged;
        steps.storeRefund(bankCharged, moneyCharged ? money : 0);
        steps.notSaved();
    }

    private void release() {
        if (released.compareAndSet(false, true)) {
            steps.release();
        }
    }

    /** Runs a buyer-thread step. A refused hop releases the gate and stores the refund, which needs no buyer thread. */
    private void hop(Runnable task) {
        try {
            buyer.run(() -> {
                try {
                    task.run();
                } catch (RuntimeException error) {
                    failed(error);
                }
            });
        } catch (RuntimeException rejected) {
            release();
            steps.failed(rejected);
            storeOnce();
        }
    }
}
