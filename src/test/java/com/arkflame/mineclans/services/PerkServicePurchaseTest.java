package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.Material;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.PerkService.Perk;
import com.arkflame.mineclans.services.PerkService.PurchaseGate;
import com.arkflame.mineclans.services.PerkService.PurchaseOutcome;
import com.arkflame.mineclans.services.PerkService.PurchaseStore;

/**
 * Perk purchase settlement with an in-memory store: charge order, refund when a save fails, and the in-flight
 * guard that stops a double click from charging twice.
 */
public class PerkServicePurchaseTest {
    private static final long NOW = 1_000L;
    private static final long DURATION = 60_000L;

    /** Fake bank: withdraw/deposit move the faction balance the way FactionManager does, and log every call. */
    private static final class FakeStore implements PurchaseStore {
        final List<String> calls = new ArrayList<>();
        final Faction clan;
        boolean failPerkSave;
        boolean failFactionSave;

        FakeStore(Faction clan) {
            this.clan = clan;
        }

        @Override
        public boolean withdraw(UUID factionId, double amount) {
            calls.add("withdraw");
            if (clan.getBalance() < amount) {
                return false;
            }
            clan.setBalance(clan.getBalance() - amount);
            return true;
        }

        @Override
        public void deposit(UUID factionId, double amount) {
            calls.add("deposit");
            clan.setBalance(clan.getBalance() + amount);
        }

        @Override
        public void saveFaction(Faction faction) {
            calls.add("saveFaction");
            if (failFactionSave) {
                throw new IllegalStateException("disk full");
            }
        }

        @Override
        public void savePerk(UUID factionId, String perkKey, long expiresAt) {
            calls.add("savePerk");
            if (failPerkSave) {
                throw new IllegalStateException("db down");
            }
        }
    }

    private static Perk perk(double price) {
        return new Perk("haste", "Haste", Material.POTION, price, DURATION, Collections.emptyList());
    }

    private static Faction clanWithBalance(double balance) {
        Faction clan = new Faction(UUID.randomUUID());
        clan.setBalance(balance);
        return clan;
    }

    @Test
    public void successfulPurchaseChargesOnceSavesClanThenPerkAndOwnsIt() {
        Faction clan = clanWithBalance(100);
        FakeStore store = new FakeStore(clan);
        Map<UUID, Map<String, Long>> active = new HashMap<>();

        PurchaseOutcome outcome = PerkService.settlePurchase(store, active, clan, perk(40), NOW);

        assertEquals(PurchaseOutcome.GRANTED, outcome);
        assertEquals(60, clan.getBalance(), 0.0001);
        assertEquals(Arrays.asList("withdraw", "saveFaction", "savePerk"), store.calls);
        assertEquals(Long.valueOf(NOW + DURATION), active.get(clan.getId()).get("haste"));
    }

    @Test
    public void insufficientFundsRefusesWithoutAnyWriteOrGrant() {
        Faction clan = clanWithBalance(10);
        FakeStore store = new FakeStore(clan);
        Map<UUID, Map<String, Long>> active = new HashMap<>();

        assertEquals(PurchaseOutcome.NO_MONEY, PerkService.settlePurchase(store, active, clan, perk(40), NOW));

        assertEquals(10, clan.getBalance(), 0.0001);
        assertTrue(store.calls.isEmpty());
        assertTrue(active.isEmpty());
    }

    @Test
    public void secondPurchaseAfterASuccessfulOneIsNotChargedTwice() {
        Faction clan = clanWithBalance(100);
        FakeStore store = new FakeStore(clan);
        Map<UUID, Map<String, Long>> active = new HashMap<>();

        assertEquals(PurchaseOutcome.GRANTED, PerkService.settlePurchase(store, active, clan, perk(60), NOW));
        assertEquals(PurchaseOutcome.NO_MONEY, PerkService.settlePurchase(store, active, clan, perk(60), NOW));

        assertEquals(40, clan.getBalance(), 0.0001);
        assertEquals(1L, store.calls.stream().filter("withdraw"::equals).count());
    }

    @Test
    public void perkSaveFailureRefundsTheClanAndLeavesThePerkUnowned() {
        Faction clan = clanWithBalance(100);
        FakeStore store = new FakeStore(clan);
        store.failPerkSave = true;
        Map<UUID, Map<String, Long>> active = new HashMap<>();

        try {
            PerkService.settlePurchase(store, active, clan, perk(40), NOW);
            fail("the save failure must propagate so the caller logs it");
        } catch (IllegalStateException expected) {
            assertEquals("db down", expected.getMessage());
        }

        assertEquals("balance restored after the refund", 100, clan.getBalance(), 0.0001);
        assertEquals(Arrays.asList("withdraw", "saveFaction", "savePerk", "deposit", "saveFaction"), store.calls);
        assertTrue("perk must not be owned after a failed save", active.isEmpty());
    }

    @Test
    public void clanSaveFailureAlsoRefundsAndLeavesThePerkUnowned() {
        Faction clan = clanWithBalance(100);
        FakeStore store = new FakeStore(clan);
        store.failFactionSave = true;
        Map<UUID, Map<String, Long>> active = new HashMap<>();

        try {
            PerkService.settlePurchase(store, active, clan, perk(40), NOW);
            fail("expected the failure to propagate");
        } catch (IllegalStateException expected) {
            assertEquals("disk full", expected.getMessage());
        }

        assertEquals(100, clan.getBalance(), 0.0001);
        assertTrue(active.isEmpty());
        assertFalse(store.calls.contains("savePerk"));
    }

    /** Submitter that refuses synchronously, as a pool does once shutdown has begun and the throw escapes the call. */
    private static CompletableFuture<Void> throwingSubmitter(Runnable task) {
        throw new RejectedExecutionException("database executor shutting down");
    }

    @Test
    public void synchronousSubmitRejectionReleasesTheClanGateAndNeverRunsTheBody() {
        PurchaseGate gate = new PurchaseGate();
        UUID clan = UUID.randomUUID();
        AtomicInteger ran = new AtomicInteger();
        assertTrue(gate.tryEnter(clan));

        CompletableFuture<Void> outcome = PerkService.submitPurchase(gate, clan,
                PerkServicePurchaseTest::throwingSubmitter, () -> ran.incrementAndGet());

        assertTrue("the rejection must surface to the caller's exceptionally handler", outcome.isCompletedExceptionally());
        assertEquals("the body must not run when the pool refused it", 0, ran.get());
        assertTrue("a rejected purchase must not lock the clan out until restart", gate.tryEnter(clan));
    }

    @Test
    public void refusedFutureReleasesTheClanGate() {
        PurchaseGate gate = new PurchaseGate();
        UUID clan = UUID.randomUUID();
        assertTrue(gate.tryEnter(clan));

        CompletableFuture<Void> outcome = PerkService.submitPurchase(gate, clan, task -> {
            CompletableFuture<Void> failed = new CompletableFuture<>();
            failed.completeExceptionally(new RejectedExecutionException("refused"));
            return failed;
        }, () -> { });

        assertTrue(outcome.isCompletedExceptionally());
        assertTrue(gate.tryEnter(clan));
    }

    @Test
    public void completedPurchaseReleasesTheClanGateAfterTheBodyRuns() {
        PurchaseGate gate = new PurchaseGate();
        UUID clan = UUID.randomUUID();
        AtomicInteger ran = new AtomicInteger();
        assertTrue(gate.tryEnter(clan));

        CompletableFuture<Void> outcome = PerkService.submitPurchase(gate, clan,
                task -> CompletableFuture.runAsync(task), () -> ran.incrementAndGet());
        outcome.join();

        assertEquals(1, ran.get());
        assertTrue(gate.tryEnter(clan));
    }

    @Test
    public void inFlightGateAdmitsExactlyOnePurchaseUnderConcurrentClicks() throws Exception {
        PurchaseGate gate = new PurchaseGate();
        UUID clan = UUID.randomUUID();
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger admitted = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    if (gate.tryEnter(clan)) {
                        admitted.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
            assertEquals("only one click may start a purchase", 1, admitted.get());
            gate.leave(clan);
            assertTrue("gate reopens once the purchase settles", gate.tryEnter(clan));
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    /**
     * Two buy clicks land together, the way a double-click does: each goes through the gate and the submitter, as
     * PerkService.purchase does. However the threads interleave, the clan is charged exactly once and owns the perk.
     */
    @Test
    public void twoConcurrentBuyAttemptsChargeTheClanOnce() throws Exception {
        Faction clan = clanWithBalance(100);
        FakeStore store = new FakeStore(clan);
        Map<UUID, Map<String, Long>> active = new ConcurrentHashMap<>();
        PurchaseGate gate = new PurchaseGate();
        Perk haste = perk(60);
        CyclicBarrier together = new CyclicBarrier(2);
        AtomicInteger settled = new AtomicInteger();
        AtomicInteger granted = new AtomicInteger();
        ExecutorService clicks = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> attempts = new ArrayList<>();
            for (int click = 0; click < 2; click++) {
                attempts.add(clicks.submit(() -> {
                    together.await(10, TimeUnit.SECONDS);
                    if (gate.tryEnter(clan.getId())) {
                        PerkService.submitPurchase(gate, clan.getId(),
                                task -> CompletableFuture.runAsync(task),
                                () -> {
                                    if (PerkService.settlePurchase(store, active, clan, haste, NOW)
                                            == PurchaseOutcome.GRANTED) {
                                        granted.incrementAndGet();
                                    }
                                    settled.incrementAndGet();
                                }).join();
                    }
                    return null;
                }));
            }
            for (Future<?> attempt : attempts) {
                attempt.get(30, TimeUnit.SECONDS);
            }
        } finally {
            clicks.shutdownNow();
            assertTrue(clicks.awaitTermination(10, TimeUnit.SECONDS));
        }

        assertEquals("the second click must not reach the bank once the first is settled", 1, granted.get());
        assertEquals(1L, store.calls.stream().filter("withdraw"::equals).count());
        assertEquals(40, clan.getBalance(), 0.0001);
        assertTrue(active.get(clan.getId()).containsKey("haste"));
        assertTrue(settled.get() >= 1);
    }
}
