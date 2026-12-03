package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DurationFormatTest {

    private static final long SECOND = 1_000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    @Test
    public void wholeSecondsDropsTheRemainderAndClampsNegatives() {
        assertEquals(0L, DurationFormat.wholeSeconds(-5_000L));
        assertEquals(0L, DurationFormat.wholeSeconds(999L));
        assertEquals(1L, DurationFormat.wholeSeconds(1_999L));
        assertEquals(300L, DurationFormat.wholeSeconds(300_000L));
    }

    @Test
    public void localizedUsesTheLabelsAndTwoLargestUnits() {
        assertEquals("45s", DurationFormat.localized(45L, "d", "h", "m", "s"));
        assertEquals("2m", DurationFormat.localized(120L, "d", "h", "m", "s"));
        assertEquals("1h 2m", DurationFormat.localized(3_725L, "d", "h", "m", "s"));
        assertEquals("1d 1h 1m", DurationFormat.localized(90_061L, "d", "h", "m", "s"));
        assertEquals("0s", DurationFormat.localized(-10L, "d", "h", "m", "s"));
    }

    @Test
    public void compactAgeFormatsSubMinuteAsLessThanOneMinute() {
        assertEquals("<1m", DurationFormat.compactAge(0));
        assertEquals("<1m", DurationFormat.compactAge(MINUTE - 1));
    }

    @Test
    public void compactAgeFormatsMinutesHoursAndDays() {
        assertEquals("1m", DurationFormat.compactAge(MINUTE));
        assertEquals("45m", DurationFormat.compactAge(45 * MINUTE + 999));
        assertEquals("1h 0m", DurationFormat.compactAge(HOUR));
        assertEquals("3h 10m", DurationFormat.compactAge(3 * HOUR + 10 * MINUTE));
        assertEquals("2d 0h", DurationFormat.compactAge(2 * DAY));
        assertEquals("2d 4h", DurationFormat.compactAge(2 * DAY + 4 * HOUR + 30 * MINUTE));
    }

    @Test
    public void compactAgeTreatsNegativeElapsedTimeAsZero() {
        assertEquals("<1m", DurationFormat.compactAge(-5 * DAY));
    }

    @Test
    public void clockShowsHoursMinutesAndSecondsWhenNonZero() {
        assertEquals("1H 5M 3S", DurationFormat.clock(HOUR + 5 * MINUTE + 3 * SECOND, "H", "M", "S"));
        assertEquals("2H", DurationFormat.clock(2 * HOUR, "H", "M", "S"));
        assertEquals("15M", DurationFormat.clock(15 * MINUTE, "H", "M", "S"));
    }

    @Test
    public void clockAlwaysShowsSomethingEvenAtZero() {
        assertEquals("0S", DurationFormat.clock(0L, "H", "M", "S"));
        assertEquals("0S", DurationFormat.clock(-4 * SECOND, "H", "M", "S"));
        assertEquals("7s", DurationFormat.clock(7 * SECOND, "h", "m", "s"));
    }
}
