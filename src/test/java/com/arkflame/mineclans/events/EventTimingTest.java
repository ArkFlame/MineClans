package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EventTimingTest {

    @Test
    public void nextEventIsIntervalPlusOneSecondAhead() {
        assertEquals(1_000_000L + 60_000L * 30 + 1000L, EventTiming.nextEventTime(1_000_000L, 30));
    }

    @Test
    public void finishIsTimeLimitPlusOneSecondAhead() {
        assertEquals(1_000_000L + 60_000L * 5 + 1000L, EventTiming.eventFinishTime(1_000_000L, 5));
    }

    @Test
    public void largeIntervalDoesNotOverflowIntMath() {
        // 40,000 minutes is 2.4e9 ms, which overflows a 32-bit int if multiplied before widening.
        long now = 1_700_000_000_000L;
        assertEquals(now + 40_000L * 60_000L + 1000L, EventTiming.nextEventTime(now, 40_000));
        assertEquals(now + 40_000L * 60_000L + 1000L, EventTiming.eventFinishTime(now, 40_000));
    }
}
