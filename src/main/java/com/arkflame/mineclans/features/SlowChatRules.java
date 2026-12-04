package com.arkflame.mineclans.features;

/**
 * Pure rules for slow mode in clan chat: how the command argument is read, how long a player still has to wait, and
 * how that wait is shown in whole seconds. No server types, so the rules run in plain unit tests.
 */
public final class SlowChatRules {
    /** Longest slow mode a clan may set, in seconds. */
    public static final int MAX_SECONDS = 3600;

    /** Marks a player who has never sent a slowed message. Times are epoch millis, so this can never be a real send. */
    public static final long NEVER = Long.MIN_VALUE;

    private SlowChatRules() {
    }

    /**
     * Reads the seconds typed after {@code /f slowchat}. {@code off} and {@code 0} give 0 (slow mode off). A whole
     * number from 1 to {@link #MAX_SECONDS} gives that many seconds. Anything else gives -1.
     */
    public static int parseSeconds(String text) {
        if (text == null) {
            return -1;
        }
        String trimmed = text.trim();
        if ("off".equalsIgnoreCase(trimmed)) {
            return 0;
        }
        if (trimmed.isEmpty() || !trimmed.chars().allMatch(Character::isDigit) || trimmed.length() > 4) {
            return -1;
        }
        int seconds = Integer.parseInt(trimmed);
        return seconds <= MAX_SECONDS ? seconds : -1;
    }

    /**
     * Milliseconds the player still has to wait before the next message, given when they last sent one. Zero means the
     * message may go now.
     */
    public static long remainingMillis(long lastSentMillis, long now, long cooldownMillis) {
        if (lastSentMillis == NEVER || cooldownMillis <= 0) {
            return 0;
        }
        long remaining = cooldownMillis - (now - lastSentMillis);
        return Math.max(0, remaining);
    }

    /** Rounds a wait up to whole seconds, so a player is never told to wait 0 seconds while still blocked. */
    public static int roundUpSeconds(long millis) {
        if (millis <= 0) {
            return 0;
        }
        return (int) ((millis + 999) / 1000);
    }
}
