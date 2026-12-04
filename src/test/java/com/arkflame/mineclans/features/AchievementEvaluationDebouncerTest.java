package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.Arrays;
import java.util.UUID;

import org.junit.Test;

public class AchievementEvaluationDebouncerTest {

    private static final long WINDOW = 5000L;

    @Test
    public void firstChangeRunsNowAndLaterChangesInsideThePendingRunAreCoalesced() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID clan = UUID.randomUUID();

        assertEquals(0L, debouncer.request(clan, 0L));
        assertEquals("a second change while one run is pending adds no run", -1L, debouncer.request(clan, 100L));
    }

    @Test
    public void aRunThatJustStartedMakesTheNextChangeWaitForTheWindow() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID clan = UUID.randomUUID();
        debouncer.request(clan, 0L);
        debouncer.started(clan, 0L);

        assertEquals(4000L, debouncer.request(clan, 1000L));
    }

    @Test
    public void atMostOneRunPerWindowPerClan() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID clan = UUID.randomUUID();
        debouncer.request(clan, 0L);
        debouncer.started(clan, 0L);

        // A change inside the window schedules one run at the window end; more changes join that run.
        assertEquals(3000L, debouncer.request(clan, 2000L));
        assertEquals(-1L, debouncer.request(clan, 2100L));
        debouncer.started(clan, 5000L);
        // Once it has run, the next change again waits for a full window: no more than one run per 5 s.
        assertEquals(5000L, debouncer.request(clan, 5000L));
    }

    @Test
    public void theWindowIsPerClan() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        debouncer.request(first, 0L);
        debouncer.started(first, 0L);

        assertEquals(0L, debouncer.request(second, 1000L));
    }

    @Test
    public void aCancelledRequestLetsTheNextChangeRunNow() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID clan = UUID.randomUUID();
        assertEquals(0L, debouncer.request(clan, 0L));

        debouncer.cancel(clan);

        assertEquals(0L, debouncer.request(clan, 10L));
    }

    @Test
    public void unchangedTiersAreNoOpAndOnlyNewTierKeysCount() {
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(WINDOW);
        UUID clan = UUID.randomUUID();

        assertTrue(debouncer.tiersChanged(clan, new HashSet<>(Arrays.asList("kills:10"))));
        assertFalse(debouncer.tiersChanged(clan, new HashSet<>(Arrays.asList("kills:10"))));
        assertFalse(debouncer.tiersChanged(clan, Collections.singleton("kills:10")));
        assertTrue(debouncer.tiersChanged(clan, new HashSet<>(Arrays.asList("kills:10", "level:2"))));
    }
}
