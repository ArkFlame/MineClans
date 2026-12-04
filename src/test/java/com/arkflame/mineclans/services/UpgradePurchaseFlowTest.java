package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.scheduler.EconomyThread;

/**
 * Seam tests for the upgrade payment chain. The wallet, the buyer-side steps and the threads are all fakes; the
 * economy hop is the real {@link EconomyThread}. Every test asserts on one shared, ordered event log.
 */
public class UpgradePurchaseFlowTest {
    private static final String SERVER = "flow-test-server";
    private static final String REGION = "flow-test-region";
    private static final double PRICE = 50.0;

    private ExecutorService server;
    private ExecutorService region;

    @Before
    public void startThreads() {
        server = Executors.newSingleThreadExecutor(r -> new Thread(r, SERVER));
        region = Executors.newSingleThreadExecutor(r -> new Thread(r, REGION));
    }

    @After
    public void stopThreads() throws InterruptedException {
        server.shutdownNow();
        region.shutdownNow();
        server.awaitTermination(5, TimeUnit.SECONDS);
        region.awaitTermination(5, TimeUnit.SECONDS);
    }

    /** One ordered log shared by the wallet and the steps, so tests can assert the real order. */
    static final class Log {
        final List<String> events = Collections.synchronizedList(new ArrayList<>());

        void add(String event) {
            events.add(event);
        }

        int count(String prefix) {
            int n = 0;
            synchronized (events) {
                for (String event : events) {
                    if (event.startsWith(prefix)) n++;
                }
            }
            return n;
        }

        List<String> snapshot() {
            synchronized (events) {
                return new ArrayList<>(events);
            }
        }
    }

    /** Wallet fake. Each call runs on the economy thread it is given, and records whether it did. */
    static final class FakeWallet implements UpgradePurchaseFlow.Wallet {
        final Log log;
        final EconomyThread economy;
        boolean withdrawOk = true;
        RuntimeException withdrawFailure;

        FakeWallet(Log log, EconomyThread economy) {
            this.log = log;
            this.economy = economy;
        }

        private static String where() {
            return Thread.currentThread().getName().equals(SERVER) ? "@economy" : "";
        }

        @Override
        public CompletableFuture<Double> balance() {
            return economy.call(() -> {
                log.add("balance" + where());
                return 100.0;
            });
        }

        @Override
        public CompletableFuture<Boolean> withdraw(double amount) {
            return economy.call(() -> {
                log.add("withdraw:" + (int) amount + where());
                if (withdrawFailure != null) throw withdrawFailure;
                return withdrawOk;
            });
        }

        @Override
        public CompletableFuture<Boolean> deposit(double amount) {
            return economy.call(() -> {
                log.add("deposit:" + (int) amount + where());
                return true;
            });
        }
    }

    /** Buyer-side steps fake. Each step records itself and can be told to fail. */
    static final class FakeSteps implements UpgradePurchaseFlow.Steps {
        final Log log;
        boolean checkResult = true;
        boolean bankResult = true;
        RuntimeException takeItemsFailure;
        RuntimeException advanceRejection;
        CompletableFuture<Boolean> advanceResult = CompletableFuture.completedFuture(true);

        FakeSteps(Log log) {
            this.log = log;
        }

        @Override
        public boolean check(Double balance) {
            log.add("check:" + balance);
            return checkResult;
        }

        @Override
        public CompletableFuture<Boolean> chargeBank() {
            log.add("chargeBank");
            return CompletableFuture.completedFuture(bankResult);
        }

        @Override
        public void returnBank() {
            log.add("returnBank");
        }

        @Override
        public void takeItems() {
            log.add("takeItems");
            if (takeItemsFailure != null) throw takeItemsFailure;
        }

        @Override
        public void giveItems() {
            log.add("giveItems");
        }

        @Override
        public CompletableFuture<Boolean> advance() {
            log.add("advance");
            if (advanceRejection != null) throw advanceRejection;
            return advanceResult;
        }

        @Override
        public void storeRefund(boolean fromBank, double amount) {
            log.add("storeRefund:" + (fromBank ? "bank" : "wallet") + ":" + (int) amount);
        }

        @Override
        public void declined() {
            log.add("declined");
        }

        @Override
        public void succeeded() {
            log.add("succeeded");
        }

        @Override
        public void notSaved() {
            log.add("notSaved");
        }

        @Override
        public void failed(Throwable error) {
            log.add("failed");
        }

        @Override
        public void release() {
            log.add("release");
        }
    }

    /** The economy hop that runs everything on the calling thread: a synchronous, single-thread test world. */
    private static EconomyThread inlineEconomy() {
        return new EconomyThread(() -> true, Runnable::run);
    }

    /** Runs the whole chain synchronously on the test thread. */
    private static void runInline(Log log, FakeWallet wallet, FakeSteps steps, boolean fromWallet) {
        new UpgradePurchaseFlow(wallet, Runnable::run, steps, PRICE)
                .start(wallet.balance(), false, fromWallet);
    }

    @Test
    public void successRunsStepsInOrderAndReleasesBeforeAnnouncing() {
        Log log = new Log();
        runInline(log, new FakeWallet(log, inlineEconomy()), new FakeSteps(log), true);
        assertEquals(Arrays.asList("balance", "check:100.0", "withdraw:50", "takeItems", "advance", "release",
                "succeeded"), log.snapshot());
    }

    @Test
    public void insufficientFundsRefusesBeforeAnyWithdraw() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        steps.checkResult = false;
        runInline(log, new FakeWallet(log, inlineEconomy()), steps, true);
        assertEquals(Arrays.asList("balance", "check:100.0", "release"), log.snapshot());
    }

    @Test
    public void bankRefusalReleasesAndDeclinesWithoutAdvance() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        steps.bankResult = false;
        new UpgradePurchaseFlow(new FakeWallet(log, inlineEconomy()), Runnable::run, steps, PRICE)
                .start(CompletableFuture.completedFuture(100.0), true, false);
        assertEquals(Arrays.asList("check:100.0", "chargeBank", "release", "declined"), log.snapshot());
    }

    @Test
    public void databaseFailureStoresRefundExactlyOnceAndNeverPaysTwice() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        CompletableFuture<Boolean> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("disk full"));
        steps.advanceResult = failed;
        runInline(log, new FakeWallet(log, inlineEconomy()), steps, true);
        assertEquals(1, log.count("storeRefund:wallet:50"));
        assertEquals(1, log.count("notSaved"));
        assertEquals(1, log.count("release"));
        assertEquals(0, log.count("giveItems"));
        assertEquals(0, log.count("deposit"));
        assertEquals(0, log.count("succeeded"));
    }

    @Test
    public void unappliedAdvanceAlsoStoresRefundOnce() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        steps.advanceResult = CompletableFuture.completedFuture(false);
        runInline(log, new FakeWallet(log, inlineEconomy()), steps, true);
        assertEquals(1, log.count("storeRefund:wallet:50"));
        assertEquals(0, log.count("deposit"));
        assertEquals(0, log.count("succeeded"));
    }

    @Test
    public void rejectedAdvanceRefundsWalletAndItemsOnceNowAndReleasesGate() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        steps.advanceRejection = new RejectedExecutionException("shutting down");
        runInline(log, new FakeWallet(log, inlineEconomy()), steps, true);
        assertEquals(1, log.count("deposit:50"));
        assertEquals(1, log.count("giveItems"));
        assertEquals(1, log.count("release"));
        assertEquals(0, log.count("storeRefund"));
        assertEquals(0, log.count("succeeded"));
    }

    @Test
    public void exceptionMidChainReleasesGateAndRefundsWalletOnce() {
        Log log = new Log();
        FakeSteps steps = new FakeSteps(log);
        steps.takeItemsFailure = new IllegalStateException("Upgrade items changed during payment");
        runInline(log, new FakeWallet(log, inlineEconomy()), steps, true);
        assertEquals(1, log.count("release"));
        assertEquals(1, log.count("deposit:50"));
        assertEquals(1, log.count("giveItems"));
        assertEquals(0, log.count("advance"));
        assertEquals(1, log.count("failed"));
    }

    @Test
    public void withdrawFailureReleasesGateAndRefundsNothing() {
        Log log = new Log();
        FakeWallet wallet = new FakeWallet(log, inlineEconomy());
        wallet.withdrawFailure = new IllegalStateException("vault threw");
        FakeSteps steps = new FakeSteps(log);
        runInline(log, wallet, steps, true);
        assertEquals(1, log.count("release"));
        assertEquals(0, log.count("deposit"));
        assertEquals(0, log.count("advance"));
    }

    @Test
    public void withdrawDeclinedByVaultReleasesGateAndDeclines() {
        Log log = new Log();
        FakeWallet wallet = new FakeWallet(log, inlineEconomy());
        wallet.withdrawOk = false;
        runInline(log, wallet, new FakeSteps(log), true);
        assertEquals(Arrays.asList("balance", "check:100.0", "withdraw:50", "release", "declined"), log.snapshot());
    }

    /**
     * The buyer must return from start() while the economy thread is still parked on the balance read. The chain then
     * finishes after the economy thread is released, with the withdraw on the economy thread and the rest on the buyer.
     */
    @Test
    public void regionThreadIsNeverBlockedWhileTheEconomyThreadIsParked() throws Exception {
        CountDownLatch parked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        EconomyThread economy = new EconomyThread(() -> SERVER.equals(Thread.currentThread().getName()),
                server::execute);
        Log log = new Log();
        FakeWallet wallet = new FakeWallet(log, economy);
        FakeSteps steps = new FakeSteps(log);
        steps.advanceResult = CompletableFuture.completedFuture(true);
        Runnable succeededHook = () -> finished.countDown();
        UpgradePurchaseFlow.Steps observed = new UpgradePurchaseFlow.Steps() {
            @Override public boolean check(Double balance) { return steps.check(balance); }
            @Override public CompletableFuture<Boolean> chargeBank() { return steps.chargeBank(); }
            @Override public void returnBank() { steps.returnBank(); }
            @Override public void takeItems() { steps.takeItems(); }
            @Override public void giveItems() { steps.giveItems(); }
            @Override public CompletableFuture<Boolean> advance() { return steps.advance(); }
            @Override public void storeRefund(boolean fromBank, double amount) { steps.storeRefund(fromBank, amount); }
            @Override public void declined() { steps.declined(); }
            @Override public void succeeded() { steps.succeeded(); succeededHook.run(); }
            @Override public void notSaved() { steps.notSaved(); }
            @Override public void failed(Throwable error) { steps.failed(error); }
            @Override public void release() { steps.release(); }
        };

        server.execute(() -> {
            parked.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(parked.await(5, TimeUnit.SECONDS));

        Future<Boolean> returnedWhileParked = region.submit(() -> {
            new UpgradePurchaseFlow(wallet, region::execute, observed, PRICE).start(wallet.balance(), false, true);
            return release.getCount() == 1;
        });
        assertTrue("start() must return before the economy thread is released",
                returnedWhileParked.get(5, TimeUnit.SECONDS));
        assertFalse("the chain cannot finish while the economy thread is parked", finished.await(50, TimeUnit.MILLISECONDS));

        release.countDown();
        assertTrue("the chain must finish once the economy call completes", finished.await(5, TimeUnit.SECONDS));
        assertEquals(1, log.count("withdraw:50@economy"));
        assertEquals(1, log.count("release"));
        assertEquals(1, log.count("succeeded"));
        assertTrue("the wallet balance read ran on the economy thread", log.count("balance@economy") == 1);
    }
}
