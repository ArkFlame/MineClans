package com.arkflame.mineclans.utils;

/**
 * The one place that turns a span of time into text. Pure arithmetic, no Bukkit or database access, so every
 * formatter is unit tested on the host. Negative spans (clock skew, a moved clock) count as zero everywhere.
 *
 * <ul>
 * <li>{@link #wholeSeconds}: milliseconds to whole seconds;</li>
 * <li>{@link #localized}: seconds with the unit labels from the message catalog, e.g. "1h 2m";</li>
 * <li>{@link #compactAge}: an elapsed time for "seen" and log lines, e.g. "3h 10m" or "&lt;1m";</li>
 * <li>{@link #clock}: a countdown with fixed unit letters, e.g. "1H 5M 3S".</li>
 * </ul>
 */
public final class DurationFormat {
    private static final long SECOND = 1_000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    private DurationFormat() {
    }

    /** Whole seconds in a span; negative spans count as zero. */
    public static long wholeSeconds(long millis) {
        return millis <= 0L ? 0L : millis / SECOND;
    }

    /** Formats seconds with the given unit labels, largest unit first, showing at most the two largest units. */
    public static String localized(long seconds, String days, String hours, String minutes, String secs) {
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

    /** Compact elapsed time: "&lt;1m", "45m", "3h 10m", "2d 4h". */
    public static String compactAge(long millisAgo) {
        long ms = Math.max(0L, millisAgo);
        if (ms < MINUTE) {
            return "<1m";
        }
        if (ms < HOUR) {
            return (ms / MINUTE) + "m";
        }
        if (ms < DAY) {
            return (ms / HOUR) + "h " + ((ms % HOUR) / MINUTE) + "m";
        }
        return (ms / DAY) + "d " + ((ms % DAY) / HOUR) + "h";
    }

    /**
     * Countdown as "1H 5M 3S". Hours and minutes appear when they are above zero; seconds always appear when
     * nothing else does, so the result is never empty.
     */
    public static String clock(long millis, String hourUnit, String minuteUnit, String secondUnit) {
        long ms = Math.max(0L, millis);
        long hours = ms / HOUR;
        long minutes = (ms % HOUR) / MINUTE;
        long seconds = (ms % MINUTE) / SECOND;
        StringBuilder out = new StringBuilder();
        if (hours > 0) {
            out.append(hours).append(hourUnit).append(' ');
        }
        if (minutes > 0) {
            out.append(minutes).append(minuteUnit).append(' ');
        }
        if (seconds > 0 || out.length() == 0) {
            out.append(seconds).append(secondUnit);
        }
        return out.toString().trim();
    }
}
