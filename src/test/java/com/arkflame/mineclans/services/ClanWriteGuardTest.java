package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.arkflame.mineclans.services.ClanWrites.Outcome;
import com.arkflame.mineclans.services.UpgradeRefund.Funds;

/**
 * Clan-keyed writes that run on the database thread (warps, homes, refunds) must be skipped once the clan is
 * marked, must not hold anything while they are slow, and must say whether they were admitted.
 */
public class ClanWriteGuardTest {

    private static final long WAIT_MILLIS = TimeUnit.SECONDS.toMillis(5);

    /** Warps: a set in flight finishes; a set admitted after the mark is not stored and reports not admitted. */
    @Test
    public void warpSetInFlightFinishesAndLaterWarpSetIsNotStored() throws Exception {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Map<String, String> warps = new HashMap<>();
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Outcome<Boolean>> inFlight = new AtomicReference<>();

        Thread warpSet = new Thread(() -> {
            try {
                inFlight.set(ClanWrites.run(tombstones, clan, () -> {
                    inside.countDown();
                    awaitQuietly(release);
                    warps.put("spawn", "world,1,2,3");
                    return true;
                }));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
        warpSet.start();
        assertTrue(inside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        // The disband marks the clan while the warp set is still running; the mark does not wait for it.
        tombstones.mark(clan);
        assertTrue(tombstones.isDisbanded(clan));

        Outcome<Boolean> late = ClanWrites.run(tombstones, clan, () -> {
            warps.put("late", "world,4,5,6");
            return true;
        });
        assertFalse(late.admitted);
        assertNull(late.value);
        assertFalse(warps.containsKey("late"));

        release.countDown();
        warpSet.join(WAIT_MILLIS);
        assertFalse(warpSet.isAlive());
        assertTrue(inFlight.get().admitted);
        assertTrue(inFlight.get().value);
        assertEquals("world,1,2,3", warps.get("spawn"));
        assertTrue(tombstones.awaitWriters(clan, WAIT_MILLIS));
    }

    /** Homes: a set for a marked clan is skipped even when the slot check would have allowed it. */
    @Test
    public void homeSetAfterDisbandIsSkippedNotReportedAsSaved() throws Exception {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Map<String, String> homes = new HashMap<>();
        int slots = 3;

        Outcome<String> first = ClanWrites.run(tombstones, clan, () -> {
            if (homes.size() >= slots) return null;
            homes.put("home", "world,0,64,0");
            return "home";
        });
        assertTrue(first.admitted);
        assertEquals("home", first.value);

        tombstones.mark(clan);
        Outcome<String> afterDisband = ClanWrites.run(tombstones, clan, () -> {
            homes.put("second", "world,1,64,1");
            return "second";
        });
        assertFalse(afterDisband.admitted);
        assertNull(afterDisband.value);
        assertEquals(1, homes.size());
    }

    /** Homes: a set admitted before the mark is still in flight, so the disband waits for it to drain. */
    @Test
    public void homeSetInFlightIsDrainedBeforeDelete() throws Exception {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<String> rows = new ArrayList<>();

        Thread homeSet = new Thread(() -> {
            try {
                ClanWrites.run(tombstones, clan, () -> {
                    inside.countDown();
                    awaitQuietly(release);
                    rows.add("home");
                    return true;
                });
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
        homeSet.start();
        assertTrue(inside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        tombstones.mark(clan);

        CountDownLatch drained = new CountDownLatch(1);
        Thread disband = new Thread(() -> {
            tombstones.awaitWriters(clan, WAIT_MILLIS);
            drained.countDown();
        });
        disband.start();
        assertEquals(1L, drained.getCount());

        release.countDown();
        assertTrue(drained.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertEquals(1, rows.size());
    }

    /**
     * Refunds are owed to a player and are not clan-keyed storage, so a clan mark must not drop them. While the
     * refund write is blocked, the mark still returns at once, and the refund is still delivered afterwards.
     */
    @Test
    public void refundForDisbandedClanIsStillDeliveredAndMarkDoesNotWait() throws Exception {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        CountDownLatch insertInside = new CountDownLatch(1);
        CountDownLatch releaseInsert = new CountDownLatch(1);
        CountDownLatch markReturned = new CountDownLatch(1);
        BlockingStore store = new BlockingStore(insertInside, releaseInsert);
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        UpgradeRefund refund = UpgradeRefund.create(player, clan, Funds.WALLET, 250.0, "items: []");

        Thread writer = new Thread(() -> queue.add(refund));
        writer.start();
        assertTrue(insertInside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        Thread disband = new Thread(() -> {
            tombstones.mark(clan);
            markReturned.countDown();
        });
        disband.start();
        assertTrue("mark() blocked behind a refund write", markReturned.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        releaseInsert.countDown();
        writer.join(WAIT_MILLIS);
        assertFalse(writer.isAlive());
        List<UpgradeRefund> delivered = queue.claimForDelivery(player);
        assertEquals(1, delivered.size());
        assertEquals(250.0, delivered.get(0).money, 0.0);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Refund store whose first insert parks on a latch, so the test controls exactly when the write ends. */
    private static final class BlockingStore implements UpgradeRefundQueue.Store {
        private final Map<String, UpgradeRefund> rows = new HashMap<>();
        private final CountDownLatch entered;
        private final CountDownLatch release;

        BlockingStore(CountDownLatch entered, CountDownLatch release) {
            this.entered = entered;
            this.release = release;
        }

        @Override
        public synchronized void insert(UpgradeRefund refund) {
            entered.countDown();
            awaitQuietly(release);
            rows.put(refund.id, refund);
        }

        @Override
        public synchronized List<UpgradeRefund> pendingFor(UUID playerId) {
            List<UpgradeRefund> pending = new ArrayList<>();
            for (UpgradeRefund refund : rows.values()) {
                if (refund.playerId.equals(playerId)) pending.add(refund);
            }
            return pending;
        }

        @Override
        public synchronized void delete(UpgradeRefund refund) {
            rows.remove(refund.id);
        }
    }
}
