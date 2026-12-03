package com.arkflame.mineclans.tasks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InactiveMemberTaskTest {
    private static final long DAY = InactiveMemberTask.DAY_MILLIS;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void cutoffIsDaysBeforeNow() {
        assertEquals(NOW, InactiveMemberTask.cutoff(NOW, 0));
        assertEquals(NOW - 7 * DAY, InactiveMemberTask.cutoff(NOW, 7));
        assertEquals(NOW - 30 * DAY, InactiveMemberTask.cutoff(NOW, 30));
    }

    @Test
    public void loginOlderThanCutoffIsInactive() {
        long cutoff = InactiveMemberTask.cutoff(NOW, 7);
        assertTrue(InactiveMemberTask.isInactive(cutoff - 1, cutoff));
        assertFalse(InactiveMemberTask.isInactive(cutoff, cutoff));
        assertFalse(InactiveMemberTask.isInactive(NOW, cutoff));
    }

    @Test
    public void neverSeenPlayersAreNotInactive() {
        long cutoff = InactiveMemberTask.cutoff(NOW, 7);
        assertFalse(InactiveMemberTask.isInactive(0L, cutoff));
        assertFalse(InactiveMemberTask.isInactive(-1L, cutoff));
    }

    @Test
    public void onlineAndLeaderMembersAreNeverKicked() {
        long cutoff = InactiveMemberTask.cutoff(NOW, 7);
        long longAgo = cutoff - DAY;
        assertTrue(InactiveMemberTask.kickable(false, false, longAgo, cutoff));
        assertFalse(InactiveMemberTask.kickable(true, false, longAgo, cutoff));
        assertFalse(InactiveMemberTask.kickable(false, true, longAgo, cutoff));
        assertFalse(InactiveMemberTask.kickable(false, false, NOW, cutoff));
    }
}
