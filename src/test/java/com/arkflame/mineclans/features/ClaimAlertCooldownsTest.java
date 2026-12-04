package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicIntegerArray;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimAlertRules.Kind;

public class ClaimAlertCooldownsTest {

    private static final long MINUTE = 60_000L;
    private static final long FOREVER = Long.MAX_VALUE / 4;

    private static UUID clan(int n) {
        return new UUID(0x1000L, n);
    }

    @Test
    public void firstAlertIsOpenThenHeldUntilTheCooldownPasses() {
        ClaimAlertCooldowns cooldowns = new ClaimAlertCooldowns();
        UUID c = clan(1);
        assertTrue(cooldowns.isOpen(c, Kind.RAID, 1_000L, MINUTE));
        assertTrue(cooldowns.tryClaim(c, Kind.RAID, 1_000L, MINUTE));
        assertFalse(cooldowns.isOpen(c, Kind.RAID, 30_000L, MINUTE));
        assertFalse(cooldowns.tryClaim(c, Kind.RAID, 30_000L, MINUTE));
        assertTrue(cooldowns.tryClaim(c, Kind.RAID, 1_000L + MINUTE, MINUTE));
    }

    @Test
    public void raidAndIntrusionSlotsAreIndependentForOneClan() {
        ClaimAlertCooldowns cooldowns = new ClaimAlertCooldowns();
        UUID c = clan(2);
        assertTrue(cooldowns.tryClaim(c, Kind.RAID, 5_000L, MINUTE));
        assertTrue(cooldowns.isOpen(c, Kind.INTRUSION, 5_000L, MINUTE));
        assertTrue(cooldowns.tryClaim(c, Kind.INTRUSION, 5_000L, MINUTE));
    }

    @Test
    public void pruneDropsOnlyFullyExpiredClansAboveTheCap() {
        ClaimAlertCooldowns cooldowns = new ClaimAlertCooldowns(2);
        assertTrue(cooldowns.tryClaim(clan(1), Kind.RAID, 0L, MINUTE));
        assertTrue(cooldowns.tryClaim(clan(2), Kind.RAID, 0L, MINUTE));
        assertTrue(cooldowns.tryClaim(clan(3), Kind.RAID, 0L, MINUTE));
        assertEquals(3, cooldowns.trackedClans());
        // Clan 4 arrives long after the first three cooldowns: the map is over the cap, so they are dropped.
        assertTrue(cooldowns.tryClaim(clan(4), Kind.RAID, 10 * MINUTE, MINUTE));
        assertEquals(1, cooldowns.trackedClans());
        assertTrue("a dropped clan behaves like a never-alerted one", cooldowns.isOpen(clan(1), Kind.RAID, 10 * MINUTE,
                MINUTE));
    }

    @Test
    public void concurrentClaimsGiveExactlyOneWinnerPerClanAndKind() throws Exception {
        // Frozen clock and a cooldown that never passes: each (clan, kind) may be won exactly once, ever. A cap of 2
        // forces the prune to run on almost every claim, which is where a racing prune used to drop a fresh entry
        // and let a second thread win the same slot again.
        final int threads = 4;
        final int clans = 48;
        final int rounds = 25;
        final ClaimAlertCooldowns cooldowns = new ClaimAlertCooldowns(2);
        final AtomicIntegerArray wins = new AtomicIntegerArray(clans * Kind.values().length);
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int r = 0; r < rounds; r++) {
                        for (int c = 0; c < clans; c++) {
                            for (Kind kind : Kind.values()) {
                                if (cooldowns.tryClaim(clan(c), kind, 1_000L, FOREVER)) {
                                    wins.incrementAndGet(c * Kind.values().length + kind.ordinal());
                                }
                            }
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        for (int i = 0; i < wins.length(); i++) {
            assertEquals("slot " + i + " must be won exactly once", 1, wins.get(i));
        }
    }
}
