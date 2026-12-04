package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.Test;

import com.arkflame.mineclans.features.LoginStreakRules.Step;

public class LoginStreakRulesTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static long day(String isoInstant, ZoneId zone) {
        return LoginStreakRules.dayOf(Instant.parse(isoInstant).toEpochMilli(), zone);
    }

    @Test
    public void firstEverLoginStartsAtOneAndIsRewarded() {
        Step step = LoginStreakRules.step(null, 0, 100L, 30);

        assertEquals(1, step.streak);
        assertEquals(100L, step.lastDay);
        assertTrue(step.rewarded);
        assertFalse(step.reset);
    }

    @Test
    public void secondLoginOnTheSameDayChangesNothing() {
        Step step = LoginStreakRules.step(100L, 4, 100L, 30);

        assertEquals(4, step.streak);
        assertEquals(100L, step.lastDay);
        assertFalse(step.rewarded);
        assertFalse(step.reset);
    }

    @Test
    public void loginOnTheNextDayIncrementsTheStreak() {
        Step step = LoginStreakRules.step(100L, 4, 101L, 30);

        assertEquals(5, step.streak);
        assertEquals(101L, step.lastDay);
        assertTrue(step.rewarded);
        assertFalse(step.reset);
    }

    @Test
    public void aMissedDayResetsTheStreakToOne() {
        Step step = LoginStreakRules.step(100L, 9, 103L, 30);

        assertEquals(1, step.streak);
        assertEquals(103L, step.lastDay);
        assertTrue(step.rewarded);
        assertTrue(step.reset);
    }

    @Test
    public void streakStopsAtTheCapAndKeepsRewardingEachNewDay() {
        int streak = 0;
        Long last = null;
        int[] expected = {1, 2, 3, 3, 3};
        for (int i = 0; i < expected.length; i++) {
            Step step = LoginStreakRules.step(last, streak, 10L + i, 3);
            streak = step.streak;
            last = step.lastDay;
            assertEquals("day " + i, expected[i], streak);
            assertTrue("day " + i + " is rewarded", step.rewarded);
        }
    }

    @Test
    public void dayBoundaryFollowsTheConfiguredZone() {
        // 23:30 on Friday in New York, then 00:30 on Saturday in New York. In UTC both are Saturday.
        long friday = day("2026-12-05T04:30:00Z", NEW_YORK);
        long saturday = day("2026-12-05T05:30:00Z", NEW_YORK);
        assertEquals(friday + 1, saturday);

        assertEquals(day("2026-12-05T04:30:00Z", UTC), day("2026-12-05T05:30:00Z", UTC));

        Step inNewYork = LoginStreakRules.step(friday, 2, saturday, 30);
        Step inUtc = LoginStreakRules.step(day("2026-12-05T04:30:00Z", UTC), 2, day("2026-12-05T05:30:00Z", UTC), 30);
        assertEquals(3, inNewYork.streak);
        assertFalse(inUtc.rewarded);
    }

    @Test
    public void clockGoingBackwardsChangesNothingAndPaysNothing() {
        Step step = LoginStreakRules.step(100L, 6, 99L, 30);

        assertEquals(6, step.streak);
        assertEquals(100L, step.lastDay);
        assertFalse(step.rewarded);
        assertFalse(step.reset);
    }

    @Test
    public void unknownOrBlankZoneFallsBackToUtc() {
        assertEquals(ZoneId.of("UTC"), LoginStreakRules.zone("Mars/Olympus"));
        assertEquals(ZoneId.of("UTC"), LoginStreakRules.zone(" "));
        assertEquals(ZoneId.of("UTC"), LoginStreakRules.zone(null));
        assertEquals(NEW_YORK, LoginStreakRules.zone("America/New_York"));
    }

    @Test
    public void moneyScalesWithTheStreakAndNeverGoesNegative() {
        assertEquals(35.0, LoginStreakRules.money(5.0, 7), 0.0);
        assertEquals(0.0, LoginStreakRules.money(-5.0, 7), 0.0);
        assertEquals(0.0, LoginStreakRules.money(5.0, 0), 0.0);
    }

    @Test
    public void commandPlaceholdersUsePlayerAndStreak() {
        assertEquals("give Steve gold 3", LoginStreakRules.command("give %player% gold %streak%", "Steve", 3));
    }

    @Test
    public void dayNumberCountsWholeLocalDays() {
        assertEquals(0L, LoginStreakRules.dayOf(0L, UTC));
        assertEquals(1L, LoginStreakRules.dayOf(86_400_000L, UTC));
    }
}
