package com.arkflame.mineclans.events;

/** Pure timing arithmetic for the clan event timer (no Bukkit, no clock reads). */
public final class EventTiming {
    private EventTiming() {
    }

    /** Time the next event starts, given the current time and the interval in minutes. */
    public static long nextEventTime(long now, int intervalMinutes) {
        return now + minutesToMillis(intervalMinutes) + 1000;
    }

    /** Time the running event ends, given the current time and the limit in minutes. */
    public static long eventFinishTime(long now, int timeLimitMinutes) {
        return now + minutesToMillis(timeLimitMinutes) + 1000;
    }

    /** Widens before multiplying: int minutes * 60_000 overflows past about 35,791 minutes. */
    private static long minutesToMillis(int minutes) {
        return minutes * 60_000L;
    }
}
