package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class BloodbathPolishRulesTest {

    private static Map<String, Long> map(Object... pairs) {
        Map<String, Long> out = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], ((Number) pairs[i + 1]).longValue());
        }
        return out;
    }

    @Test
    public void topThreeOrdersByKillsThenFirstToReach() {
        Map<String, Long> kills = map("a", 5L, "b", 9L, "c", 5L, "d", 2L);
        Map<String, Long> reached = map("a", 300L, "c", 100L, "b", 900L, "d", 50L);
        assertEquals(Arrays.asList("b", "c", "a"), BloodbathRules.topClans(kills, reached, 3));
    }

    @Test
    public void topClansSkipsZeroAndCapsAtLimit() {
        Map<String, Long> kills = map("a", 0L, "b", 1L);
        assertEquals(Arrays.asList("b"), BloodbathRules.topClans(kills, map("b", 1L), 3));
        assertEquals(0, BloodbathRules.topClans(map("a", 4L), map("a", 1L), 0).size());
    }

    @Test
    public void topClansOfNothingIsEmpty() {
        assertTrue(BloodbathRules.topClans(new HashMap<String, Long>(), new HashMap<String, Long>(), 3).isEmpty());
    }

    @Test
    public void killFeedThrottleAllowsOneLinePerGap() {
        BloodbathRules.KillFeedThrottle throttle = new BloodbathRules.KillFeedThrottle(3000L);
        assertTrue(throttle.tryAcquire(10_000L));
        assertFalse(throttle.tryAcquire(12_999L));
        assertTrue(throttle.tryAcquire(13_000L));
    }

    @Test
    public void killFeedThrottleZeroGapNeverBlocks() {
        BloodbathRules.KillFeedThrottle throttle = new BloodbathRules.KillFeedThrottle(0L);
        assertTrue(throttle.tryAcquire(5L));
        assertTrue(throttle.tryAcquire(5L));
    }

    @Test
    public void scheduleDueOnlyAfterFullPeriod() {
        assertFalse(EventTiming.scheduledDue(1_000L, 30, 1_000L + 30 * 60_000L - 1));
        assertTrue(EventTiming.scheduledDue(1_000L, 30, 1_000L + 30 * 60_000L));
    }

    @Test
    public void zeroOrNegativeScheduleIsNeverDue() {
        assertFalse(EventTiming.scheduledDue(0L, 0, Long.MAX_VALUE / 2));
        assertFalse(EventTiming.scheduledDue(0L, -5, Long.MAX_VALUE / 2));
    }

    @Test
    public void scheduleHandlesLargeMinutesWithoutOverflow() {
        assertFalse(EventTiming.scheduledDue(0L, 100_000, 1_000L));
    }

}
