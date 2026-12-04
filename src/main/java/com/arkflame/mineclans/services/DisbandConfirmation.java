package com.arkflame.mineclans.services;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Two-step {@code /f disband}. The first run only asks for confirmation and opens a window; a second run of
 * {@code /f disband confirm} inside that window lets the disband go ahead. Each confirmation is used once. The state is
 * in memory only and never touches the database, so the disband itself keeps its existing async path.
 *
 * <p>Time is passed in, so the rule is testable without a clock. Players who never confirm leave an entry behind, and
 * expired entries are dropped once the map grows.
 */
public final class DisbandConfirmation {

    /** Feature name: {@code disband-confirm.yml} holds the {@code enabled} switch and the window length. */
    public static final String FEATURE = "disband-confirm";

    /** What the caller should do with one {@code /f disband} run. */
    public enum Step {
        /** Ask the player to confirm, and start (or restart) the window. */
        PROMPT,
        /** The player confirmed inside a live window; run the disband now. */
        PROCEED
    }

    private static final int PRUNE_THRESHOLD = 64;

    private final Map<UUID, Long> deadlines = new ConcurrentHashMap<>();

    /**
     * @param player the player running the command
     * @param confirmed true when the player typed {@code confirm}
     * @param windowMillis how long a prompt stays valid
     * @param now the current time in milliseconds
     */
    public Step step(UUID player, boolean confirmed, long windowMillis, long now) {
        Long deadline = deadlines.remove(player);
        if (confirmed && deadline != null && now <= deadline) {
            return Step.PROCEED;
        }
        if (deadlines.size() > PRUNE_THRESHOLD) {
            deadlines.values().removeIf(expiry -> expiry < now);
        }
        deadlines.put(player, now + windowMillis);
        return Step.PROMPT;
    }

    /** Drops a pending prompt, for example when the player quits. */
    public void clear(UUID player) {
        deadlines.remove(player);
    }

    /** Number of pending prompts still stored, expired or not. Exposed for tests. */
    int pending() {
        return deadlines.size();
    }
}
