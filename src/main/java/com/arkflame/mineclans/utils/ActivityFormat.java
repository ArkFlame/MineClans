package com.arkflame.mineclans.utils;

/**
 * Pure helpers for member activity output. No Bukkit or database access, so
 * they can be unit tested on the host.
 */
public final class ActivityFormat {

    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    private ActivityFormat() {
    }

    /**
     * Formats an elapsed time as a compact string: "<1m", "45m", "3h 10m", "2d 4h".
     * Negative input (clock skew) is treated as zero.
     */
    public static String formatAge(long millisAgo) {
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
}
