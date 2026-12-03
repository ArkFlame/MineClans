package com.arkflame.mineclans.tasks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class PlaytimeLedgerTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000abcd");

    @Test
    public void totalIsUnknownUntilTheStoredValueLoads() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.credit(PLAYER, 3_000L);
        assertNull(ledger.total(PLAYER, 0L));
        assertFalse(ledger.isLoaded(PLAYER));
    }

    @Test
    public void flushDuringLoadIsNotLost() {
        // Database holds 100 s. A flush of 5 s is taken and written while the load is still pending,
        // and the load reads the database after that write (the tracker orders them with one lock).
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.credit(PLAYER, 5_000L);
        long taken = ledger.takeWholeSeconds(PLAYER);
        assertEquals(5L, taken);
        ledger.completeWrite(PLAYER, taken, true); // not loaded yet: nothing to adjust
        ledger.loaded(PLAYER, 105L);              // read happened after the write
        assertEquals(Long.valueOf(105L), ledger.total(PLAYER, 0L));
    }

    @Test
    public void loadMergesWithFlushThatFinishedAfterIt() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 100L);            // read before the write
        ledger.credit(PLAYER, 5_000L);
        ledger.takeWholeSeconds(PLAYER);
        ledger.completeWrite(PLAYER, 5L, true); // the write landed after the read: stored follows it
        assertEquals(Long.valueOf(105L), ledger.total(PLAYER, 0L));
    }

    @Test
    public void inFlightSecondsStayVisibleUntilTheWriteFinishes() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 100L);
        ledger.credit(PLAYER, 5_500L);
        assertEquals(5L, ledger.takeWholeSeconds(PLAYER));
        assertEquals(5L, ledger.unwrittenSeconds(PLAYER));
        assertEquals(Long.valueOf(105L), ledger.total(PLAYER, 0L));
        ledger.completeWrite(PLAYER, 5L, true);
        assertEquals(0L, ledger.unwrittenSeconds(PLAYER));
        assertEquals(Long.valueOf(105L), ledger.total(PLAYER, 0L));
    }

    @Test
    public void remainderBelowOneSecondStaysPending() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.credit(PLAYER, 2_500L);
        assertEquals(2L, ledger.takeWholeSeconds(PLAYER));
        assertEquals(0L, ledger.takeWholeSeconds(PLAYER));
        ledger.credit(PLAYER, 600L);
        assertEquals(1L, ledger.takeWholeSeconds(PLAYER));
    }

    @Test
    public void failedWriteGoesBackToPending() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 100L);
        ledger.credit(PLAYER, 4_000L);
        long taken = ledger.takeWholeSeconds(PLAYER);
        ledger.restore(PLAYER, taken);
        assertEquals(4L, ledger.unwrittenSeconds(PLAYER));
        assertEquals(Long.valueOf(104L), ledger.total(PLAYER, 0L));
        assertTrue(ledger.pendingPlayers().contains(PLAYER));
    }

    @Test
    public void openSessionTimeCountsOnceInTheTotal() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 10L);
        ledger.credit(PLAYER, 2_000L);
        // 10 stored + 2 pending + 5 from the open session = 17; the open session is not counted twice.
        assertEquals(Long.valueOf(17L), ledger.total(PLAYER, 5L));
    }

    @Test
    public void offlinePlayerLosesTheCachedTotalAfterTheWrite() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 10L);
        ledger.credit(PLAYER, 1_000L);
        ledger.completeWrite(PLAYER, ledger.takeWholeSeconds(PLAYER), false);
        assertNull(ledger.storedSeconds(PLAYER));
    }

    @Test
    public void quitWithNothingToWriteForgetsTheCachedTotal() {
        // Session under one second: no write is ever started, so nothing else would drop the entry.
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 10L);
        ledger.credit(PLAYER, 400L);
        ledger.forgetOffline(PLAYER);
        assertNull(ledger.storedSeconds(PLAYER));
        assertTrue(ledger.pendingPlayers().isEmpty());
    }

    @Test
    public void forgetOfflineWaitsForTheInFlightWrite() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 10L);
        ledger.credit(PLAYER, 2_000L);
        assertEquals(2L, ledger.takeWholeSeconds(PLAYER));
        ledger.forgetOffline(PLAYER);
        assertEquals("the write still owes its seconds", Long.valueOf(10L), ledger.storedSeconds(PLAYER));
        ledger.completeWrite(PLAYER, 2L, false);
        assertNull(ledger.storedSeconds(PLAYER));
    }

    @Test
    public void forgetOfflineKeepsWholeSecondsStillPending() {
        PlaytimeLedger ledger = new PlaytimeLedger();
        ledger.loaded(PLAYER, 10L);
        ledger.credit(PLAYER, 3_000L);
        ledger.forgetOffline(PLAYER);
        assertEquals(Long.valueOf(10L), ledger.storedSeconds(PLAYER));
        assertTrue(ledger.pendingPlayers().contains(PLAYER));
    }
}
