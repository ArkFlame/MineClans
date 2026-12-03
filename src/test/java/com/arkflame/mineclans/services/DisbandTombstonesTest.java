package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

public class DisbandTombstonesTest {

    private static final long WAIT_MILLIS = TimeUnit.SECONDS.toMillis(5);

    private static DisbandTombstones tombstones(AtomicLong clock, long ttlMillis) {
        return new DisbandTombstones(clock::get, ttlMillis);
    }

    @Test
    public void unmarkedClanIsLiveAndWritesRun() {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        boolean[] ran = {false};

        assertFalse(tombstones.isDisbanded(clan));
        assertTrue(tombstones.writeIfLive(clan, () -> ran[0] = true));
        assertTrue(ran[0]);
    }

    @Test
    public void markedClanSkipsLaterWrites() {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        tombstones.mark(clan);

        boolean[] ran = {false};
        assertTrue(tombstones.isDisbanded(clan));
        assertFalse(tombstones.writeIfLive(clan, () -> ran[0] = true));
        assertFalse(ran[0]);
        assertNull(tombstones.begin(clan));
    }

    @Test
    public void otherClansAreNotAffectedByAMark() {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID gone = UUID.randomUUID();
        UUID alive = UUID.randomUUID();
        tombstones.mark(gone);

        assertTrue(tombstones.writeIfLive(alive, () -> { }));
    }

    @Test
    public void unmarkRestoresWritesWhenDisbandFails() {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        tombstones.mark(clan);
        tombstones.unmark(clan);

        assertTrue(tombstones.writeIfLive(clan, () -> { }));
    }

    @Test
    public void markExpiresAfterTtl() {
        AtomicLong clock = new AtomicLong(1_000L);
        DisbandTombstones tombstones = tombstones(clock, 500L);
        UUID clan = UUID.randomUUID();
        tombstones.mark(clan);

        clock.set(1_500L);
        assertTrue(tombstones.isDisbanded(clan));
        clock.set(1_501L);
        assertFalse(tombstones.isDisbanded(clan));
        assertTrue(tombstones.writeIfLive(clan, () -> { }));
    }

    /**
     * The disband must not wait for a slow writer: mark() only latches the flag. Here the writer is held
     * inside its write (a chest save retrying with backoff) and mark() must still return before it is released.
     */
    @Test
    public void markIsNotBlockedBySlowWriter() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        CountDownLatch writerInside = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        CountDownLatch markReturned = new CountDownLatch(1);

        Thread writer = new Thread(() -> tombstones.writeIfLive(clan, () -> {
            writerInside.countDown();
            awaitQuietly(releaseWriter);
        }));
        writer.start();
        assertTrue(writerInside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        Thread disband = new Thread(() -> {
            tombstones.mark(clan);
            markReturned.countDown();
        });
        disband.start();

        assertTrue("mark() blocked behind a slow writer", markReturned.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(tombstones.isDisbanded(clan));
        releaseWriter.countDown();
        writer.join(WAIT_MILLIS);
        disband.join(WAIT_MILLIS);
        assertFalse(writer.isAlive() || disband.isAlive());
    }

    /**
     * The delete waits for writers that began before the mark. The drain completes only after the in-flight
     * write has finished, and writers that start after the mark are skipped.
     */
    @Test
    public void awaitWritersWaitsForInFlightWriterAndLaterWritersAreSkipped() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Queue<String> events = new ConcurrentLinkedQueue<>();
        CountDownLatch writerInside = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        CountDownLatch writerDone = new CountDownLatch(1);
        CountDownLatch drainDone = new CountDownLatch(1);
        AtomicBoolean drained = new AtomicBoolean(false);

        Thread writer = new Thread(() -> {
            tombstones.writeIfLive(clan, () -> {
                events.add("write-start");
                writerInside.countDown();
                awaitQuietly(releaseWriter);
                events.add("write-end");
            });
            writerDone.countDown();
        });
        writer.start();
        assertTrue(writerInside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        tombstones.mark(clan);
        events.add("marked");
        Thread drain = new Thread(() -> {
            drained.set(tombstones.awaitWriters(clan, WAIT_MILLIS));
            events.add("drained");
            drainDone.countDown();
        });
        drain.start();

        // Writer still inside: the drain must not have finished yet.
        assertEquals(1L, drainDone.getCount());
        releaseWriter.countDown();
        assertTrue(writerDone.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(drainDone.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(drained.get());

        assertEquals("write-start", events.poll());
        assertEquals("marked", events.poll());
        assertEquals("write-end", events.poll());
        assertEquals("drained", events.poll());

        boolean[] lateRan = {false};
        assertFalse(tombstones.writeIfLive(clan, () -> lateRan[0] = true));
        assertFalse(lateRan[0]);
    }

    /** With nothing in flight the drain returns at once, and a drain that outlives its bound reports false. */
    @Test
    public void awaitWritersReturnsImmediatelyWhenIdleAndReportsTimeout() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID idle = UUID.randomUUID();
        UUID busy = UUID.randomUUID();
        tombstones.mark(idle);
        assertTrue(tombstones.awaitWriters(idle, 0L));

        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread writer = new Thread(() -> tombstones.writeIfLive(busy, () -> {
            inside.countDown();
            awaitQuietly(release);
        }));
        writer.start();
        assertTrue(inside.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        tombstones.mark(busy);
        assertFalse(tombstones.awaitWriters(busy, 0L));
        release.countDown();
        writer.join(WAIT_MILLIS);
        assertTrue(tombstones.awaitWriters(busy, 0L));
    }

    /**
     * Chest save in flight while the clan is disbanded: the page write finishes before the delete runs, and a
     * chest save admitted after the mark is skipped and reported as not saved.
     */
    @Test
    public void chestSaveInFlightFinishesAndLaterChestSaveIsSkipped() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Queue<String> pages = new ConcurrentLinkedQueue<>();
        CountDownLatch pageWriting = new CountDownLatch(1);
        CountDownLatch releasePage = new CountDownLatch(1);

        Thread chestSave = new Thread(() -> tombstones.writeIfLive(clan, () -> {
            pageWriting.countDown();
            awaitQuietly(releasePage);
            pages.add("page-1");
        }));
        chestSave.start();
        assertTrue(pageWriting.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        tombstones.mark(clan);
        releasePage.countDown();
        chestSave.join(WAIT_MILLIS);
        assertFalse(chestSave.isAlive());
        assertTrue(tombstones.awaitWriters(clan, WAIT_MILLIS));

        assertEquals("page-1", pages.poll());
        assertFalse(tombstones.writeIfLive(clan, () -> pages.add("page-2")));
        assertNull(pages.poll());
    }

    /** A claim whose chunk write is queued after the disband is not written and is not a success. */
    @Test
    public void claimAfterDisbandIsNotWrittenAndReportsClanGone() {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        int[] chunkRows = {0};
        tombstones.mark(clan);

        boolean written = tombstones.writeIfLive(clan, () -> chunkRows[0]++);

        assertFalse(written);
        assertEquals(0, chunkRows[0]);
        assertFalse(com.arkflame.mineclans.api.results.ClaimResult.CLAN_GONE.isSuccess());
        assertEquals("factions.claim.clan_gone",
                com.arkflame.mineclans.api.results.ClaimResult.CLAN_GONE.getMessagePath());
    }

    /**
     * A bank history row that starts while a disband marks the clan. The in-flight insert completes before the
     * delete; a deposit admitted after the mark is skipped so the row cannot outlive the clan.
     */
    @Test
    public void bankWriteInFlightFinishesBeforeMarkAndLaterBankWriteIsSkipped() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Queue<String> rows = new ConcurrentLinkedQueue<>();
        CountDownLatch insideInsert = new CountDownLatch(1);
        CountDownLatch releaseInsert = new CountDownLatch(1);

        Thread bankWriter = new Thread(() -> tombstones.writeIfLive(clan, () -> {
            insideInsert.countDown();
            awaitQuietly(releaseInsert);
            rows.add("bank-log-insert");
        }));
        bankWriter.start();
        assertTrue(insideInsert.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        tombstones.mark(clan);
        releaseInsert.countDown();
        bankWriter.join(WAIT_MILLIS);
        assertFalse(bankWriter.isAlive());
        assertTrue(tombstones.awaitWriters(clan, WAIT_MILLIS));

        assertEquals("bank-log-insert", rows.poll());
        assertFalse(tombstones.writeIfLive(clan, () -> rows.add("deposit-after-disband")));
        assertNull(rows.poll());
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
