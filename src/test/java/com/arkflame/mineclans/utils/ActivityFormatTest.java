package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ActivityFormatTest {

    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    @Test
    public void formatsSubMinuteAsLessThanOneMinute() {
        assertEquals("<1m", ActivityFormat.formatAge(0));
        assertEquals("<1m", ActivityFormat.formatAge(MINUTE - 1));
    }

    @Test
    public void formatsMinutes() {
        assertEquals("1m", ActivityFormat.formatAge(MINUTE));
        assertEquals("45m", ActivityFormat.formatAge(45 * MINUTE + 999));
    }

    @Test
    public void formatsHoursAndMinutes() {
        assertEquals("1h 0m", ActivityFormat.formatAge(HOUR));
        assertEquals("3h 10m", ActivityFormat.formatAge(3 * HOUR + 10 * MINUTE));
    }

    @Test
    public void formatsDaysAndHours() {
        assertEquals("2d 0h", ActivityFormat.formatAge(2 * DAY));
        assertEquals("2d 4h", ActivityFormat.formatAge(2 * DAY + 4 * HOUR + 30 * MINUTE));
    }

    @Test
    public void negativeElapsedTimeIsTreatedAsZero() {
        assertEquals("<1m", ActivityFormat.formatAge(-5 * DAY));
    }
}
