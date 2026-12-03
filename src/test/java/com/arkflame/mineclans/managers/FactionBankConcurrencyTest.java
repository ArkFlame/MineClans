package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

public class FactionBankConcurrencyTest {

    @Test
    public void interleavedDepositsAndWithdrawalsNeverLoseOrInventMoney() throws Exception {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction faction = manager.createFaction(UUID.randomUUID(), "Bank");
        assertTrue(manager.deposit(faction.getId(), 1_000_000));

        int threads = 8;
        int rounds = 500;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                results.add(pool.submit(() -> {
                    start.await();
                    int accepted = 0;
                    for (int i = 0; i < rounds; i++) {
                        if (manager.deposit(faction.getId(), 10)) accepted++;
                        if (manager.withdraw(faction.getId(), 7)) accepted++;
                    }
                    return accepted;
                }));
            }
            start.countDown();
            int accepted = 0;
            for (Future<Integer> result : results) {
                accepted += result.get(30, TimeUnit.SECONDS);
            }
            // The start balance covers every withdrawal, so every call must be accepted and the total is exact.
            assertEquals(threads * rounds * 2, accepted);
            assertEquals(1_000_000 + threads * rounds * 10.0 - threads * rounds * 7.0, faction.getBalance(), 0);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void overdraftRaceNeverDrivesBalanceNegative() throws Exception {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction faction = manager.createFaction(UUID.randomUUID(), "Race");
        assertTrue(manager.deposit(faction.getId(), 100));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                attempts.add(pool.submit(() -> {
                    start.await();
                    return manager.withdraw(faction.getId(), 10);
                }));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(30, TimeUnit.SECONDS)) succeeded++;
            }
            assertEquals(10, succeeded);
            assertEquals(0, faction.getBalance(), 0);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void concurrentDoubleDisbandIsSafeAndLeavesNoBalanceOrCacheEntry() throws Exception {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction faction = manager.createFaction(UUID.randomUUID(), "Doomed");
        assertTrue(manager.deposit(faction.getId(), 250));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> {
                start.await();
                manager.disbandFaction(faction.getId());
                return null;
            });
            Future<?> second = pool.submit(() -> {
                start.await();
                manager.disbandFaction(faction.getId());
                return null;
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, faction.getBalance(), 0);
        assertNull(manager.getFactionIfCached(faction.getId()));
        assertNull(manager.getFactionIfCached("doomed"));
        assertFalse(manager.deposit(faction.getId(), 1));
    }
}
