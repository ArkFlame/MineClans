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

    /**
     * True when a scheduled preset is due again: {@code everyMinutes} or more have passed since its last start. Zero or
     * a negative period means the preset is never scheduled, so it stays in the random pool only.
     */
    public static boolean scheduledDue(long lastStartMillis, int everyMinutes, long now) {
        if (everyMinutes <= 0) {
            return false;
        }
        return now - lastStartMillis >= minutesToMillis(everyMinutes);
    }

    /** Widens before multiplying: int minutes * 60_000 overflows past about 35,791 minutes. */
    private static long minutesToMillis(int minutes) {
        return minutes * 60_000L;
    }
}
