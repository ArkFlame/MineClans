package com.arkflame.mineclans.utils;

/** Pure playtime arithmetic and display, shared by the tracker, /f playtime and the placeholder. */
public final class PlaytimeFormat {
    private PlaytimeFormat() {
    }

    /** Whole seconds in a span; negative spans (clock moved back) count as zero. */
    public static long wholeSeconds(long millis) {
        return millis <= 0L ? 0L : millis / 1000L;
    }

    /** Formats seconds with the unit labels from the message catalog, largest unit first. */
    public static String format(long seconds, String days, String hours, String minutes, String secs) {
        long s = Math.max(0L, seconds);
        long d = s / 86_400L;
        long h = (s % 86_400L) / 3_600L;
        long m = (s % 3_600L) / 60L;
        if (d > 0L) {
            return d + days + " " + h + hours + " " + m + minutes;
        }
        if (h > 0L) {
            return h + hours + " " + m + minutes;
        }
        if (m > 0L) {
            return m + minutes;
        }
        return s + secs;
    }
}
