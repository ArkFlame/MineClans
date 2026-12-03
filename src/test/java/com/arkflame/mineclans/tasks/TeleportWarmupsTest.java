package com.arkflame.mineclans.tasks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.Test;

/** Warmup bookkeeping for {@link TeleportScheduler}: replace, cancel, due-once and cleanup. No server needed. */
public class TeleportWarmupsTest {

    private static final class Warmup implements TeleportWarmups.Timed {
        final String name;
        final long dueAt;

        Warmup(String name, long dueAt) {
            this.name = name;
            this.dueAt = dueAt;
        }

        @Override
        public long dueAt() {
            return dueAt;
        }
    }

    private static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    @Test
    public void rescheduleReplacesTheOlderWarmupSoOnlyOneRuns() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));
        table.schedule(ALICE, new Warmup("warp", 2_000));

        assertEquals(1, table.size());
        assertEquals("warp", table.get(ALICE).name);
        // The replaced home warmup is due at 1000 but must never come out of takeDue
        List<Warmup> due = table.takeDue(5_000);
        assertEquals(1, due.size());
        assertEquals("warp", due.get(0).name);
    }

    @Test
    public void dueWarmupIsHandedOutExactlyOnce() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));

        assertEquals(1, table.takeDue(1_000).size());
        assertTrue(table.takeDue(9_999).isEmpty());
        assertFalse(table.contains(ALICE));
    }

    @Test
    public void notYetDueWarmupStaysPendingAndCountsAsWaiting() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));

        assertTrue(table.takeDue(999).isEmpty());
        assertTrue(table.contains(ALICE));
        assertEquals(1, table.waiting(999).size());
        assertTrue(table.waiting(1_000).isEmpty());
    }

    @Test
    public void cancelRemovesOnlyThatPlayersWarmupAndReturnsIt() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));
        table.schedule(BOB, new Warmup("warp", 1_000));

        assertEquals("home", table.cancel(ALICE).name);
        assertNull(table.cancel(ALICE));
        assertFalse(table.contains(ALICE));
        assertTrue(table.contains(BOB));
        assertEquals(1, table.takeDue(1_000).size());
    }

    /** Quit cleanup: a cancelled warmup never comes back, even when its time passes later. */
    @Test
    public void quitCleanupLeavesNothingToRunLater() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));
        table.cancel(ALICE);
        assertTrue(table.takeDue(60_000).isEmpty());
        assertEquals(0, table.size());
    }

    @Test
    public void clearEmptiesTheTable() {
        TeleportWarmups<Warmup> table = new TeleportWarmups<>();
        table.schedule(ALICE, new Warmup("home", 1_000));
        table.schedule(BOB, new Warmup("warp", 1_000));
        table.clear();
        assertEquals(0, table.size());
        assertTrue(table.takeDue(Long.MAX_VALUE).isEmpty());
    }
}
