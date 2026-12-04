package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Decides when a clan's achievements are evaluated after a change (kill, level, claim, join, leave). At most one run
 * starts per clan per window: a change with no run pending and the window over runs now; a change inside the window
 * schedules one run at the window end, and further changes join that run. Pure and thread-safe, so the callers can
 * be on any thread; the run itself happens on the database lane.
 */
public final class AchievementEvaluationDebouncer {
    private final long windowMillis;
    private final Map<UUID, Long> lastStarted = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    private final Map<UUID, Set<String>> lastTierKeys = new HashMap<>();

    public AchievementEvaluationDebouncer(long windowMillis) {
        this.windowMillis = windowMillis;
    }

    /**
     * Registers a change at {@code now}. Returns the delay in milliseconds before the run should start (0 means now),
     * or -1 when a run is already pending for this clan and nothing more needs scheduling.
     */
    public synchronized long request(UUID clanId, long now) {
        if (!pending.add(clanId)) {
            return -1L;
        }
        Long last = lastStarted.get(clanId);
        if (last == null) {
            return 0L;
        }
        return Math.max(0L, last + windowMillis - now);
    }

    /** Called when a run starts. Changes that arrive from now on are measured against this start. */
    public synchronized void started(UUID clanId, long now) {
        pending.remove(clanId);
        lastStarted.put(clanId, now);
    }

    /**
     * Called when a requested run fails or is dropped. The next change runs right away, and the remembered tier set is
     * forgotten so that run re-checks every tier instead of trusting a set that was never fully granted.
     */
    public synchronized void cancel(UUID clanId) {
        pending.remove(clanId);
        lastTierKeys.remove(clanId);
    }

    /**
     * True when the set of tiers the clan has reached differs from the last one remembered. Tiers that are unchanged
     * need no database work. The first call for a clan counts as changed. Does not remember {@code reachedKeys}: call
     * {@link #remember} once the grant write for them has succeeded.
     */
    public synchronized boolean differs(UUID clanId, Set<String> reachedKeys) {
        Set<String> previous = lastTierKeys.get(clanId);
        return previous == null || !previous.equals(reachedKeys);
    }

    /** Remembers a tier set that was fully granted, so an identical set is skipped next time. */
    public synchronized void remember(UUID clanId, Set<String> reachedKeys) {
        lastTierKeys.put(clanId, new HashSet<>(reachedKeys));
    }

    /** {@link #differs} followed by {@link #remember}. Only for callers that do not write between the two. */
    public synchronized boolean tiersChanged(UUID clanId, Set<String> reachedKeys) {
        boolean changed = differs(clanId, reachedKeys);
        remember(clanId, reachedKeys);
        return changed;
    }
}
