package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

public class DisbandTombstonesTest {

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
     * A writer that is already running when the disband marks the clan must finish first. The mark
     * waits on the same stripe lock, so the write is recorded before the mark, and the delete that
     * follows the mark removes whatever the writer stored. Writers that start after the mark are skipped.
     */
    @Test
    public void markWaitsForInFlightWriterAndLaterWritersAreSkipped() throws InterruptedException {
        DisbandTombstones tombstones = new DisbandTombstones();
        UUID clan = UUID.randomUUID();
        Queue<String> events = new ConcurrentLinkedQueue<>();
        CountDownLatch writerInside = new CountDownLatch(1);
        CountDownLatch releaseWriter = new CountDownLatch(1);
        CountDownLatch writerDone = new CountDownLatch(1);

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
        assertTrue(writerInside.await(5, TimeUnit.SECONDS));

        Thread disband = new Thread(() -> {
            tombstones.mark(clan);
            events.add("marked");
        });
        disband.start();

        releaseWriter.countDown();
        assertTrue(writerDone.await(5, TimeUnit.SECONDS));
        disband.join(TimeUnit.SECONDS.toMillis(5));
        assertFalse(disband.isAlive());

        assertEquals("write-start", events.poll());
        assertEquals("write-end", events.poll());
        assertEquals("marked", events.poll());

        boolean[] lateRan = {false};
        assertFalse(tombstones.writeIfLive(clan, () -> lateRan[0] = true));
        assertFalse(lateRan[0]);
    }

    /**
     * Chest save in flight while the clan is disbanded: the page write finishes first (the delete that
     * follows removes it), and a chest save queued after the mark is skipped and reported as not saved.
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
        assertTrue(pageWriting.await(5, TimeUnit.SECONDS));

        Thread disband = new Thread(() -> tombstones.mark(clan));
        disband.start();
        releasePage.countDown();
        chestSave.join(TimeUnit.SECONDS.toMillis(5));
        disband.join(TimeUnit.SECONDS.toMillis(5));
        assertFalse(chestSave.isAlive() || disband.isAlive());

        assertEquals("page-1", pages.poll());
        assertFalse(tombstones.writeIfLive(clan, () -> pages.add("page-2")));
        assertEquals(null, pages.poll());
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
     * A bank history row or balance save that starts while a disband marks the clan. The in-flight insert
     * completes before the mark; a deposit queued after the mark is skipped so the row cannot outlive the clan.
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
        assertTrue(insideInsert.await(5, TimeUnit.SECONDS));

        Thread disband = new Thread(() -> tombstones.mark(clan));
        disband.start();
        releaseInsert.countDown();
        bankWriter.join(TimeUnit.SECONDS.toMillis(5));
        disband.join(TimeUnit.SECONDS.toMillis(5));
        assertFalse(bankWriter.isAlive() || disband.isAlive());

        assertEquals("bank-log-insert", rows.poll());
        assertFalse(tombstones.writeIfLive(clan, () -> rows.add("deposit-after-disband")));
        assertEquals(null, rows.poll());
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
