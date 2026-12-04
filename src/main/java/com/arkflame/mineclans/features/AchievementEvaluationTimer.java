package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Holds the trailing evaluation runs that the debouncer schedules, on the server's own scheduler rather than a thread of
 * our own. A clan has at most one trailing run; a newer one replaces it. {@link #stop} cancels every pending run and
 * refuses new ones, so nothing is evaluated after the plugin is disabled. Thread-safe.
 */
public final class AchievementEvaluationTimer {

    /** Runs a task after a delay in server ticks. The plugin's scheduler provider implements it. */
    public interface Delayed {
        ScheduledTaskHandle runLater(Runnable task, long delayTicks);
    }

    /** One scheduled run. Only the entry still held for its clan may run, so a replaced run stays silent. */
    private static final class Entry {
        final ScheduledTaskHandle handle;

        Entry(ScheduledTaskHandle handle) {
            this.handle = handle;
        }
    }

    private final Delayed scheduler;
    private final Map<UUID, Entry> trailing = new HashMap<>();
    private boolean stopped;

    public AchievementEvaluationTimer(Delayed scheduler) {
        this.scheduler = scheduler;
    }

    /**
     * Schedules {@code work} for the clan after {@code delayMillis}, replacing that clan's earlier trailing run. Returns
     * false, and schedules nothing, once stopped.
     */
    public synchronized boolean schedule(UUID clanId, long delayMillis, Runnable work) {
        if (stopped) {
            return false;
        }
        Entry previous = trailing.remove(clanId);
        if (previous != null) {
            previous.handle.cancel();
        }
        long delayTicks = Math.max(1L, (delayMillis + 49L) / 50L);
        Entry[] self = new Entry[1];
        self[0] = new Entry(scheduler.runLater(() -> fire(clanId, self[0], work), delayTicks));
        trailing.put(clanId, self[0]);
        return true;
    }

    private void fire(UUID clanId, Entry entry, Runnable work) {
        synchronized (this) {
            if (stopped || trailing.get(clanId) != entry) {
                return;
            }
            trailing.remove(clanId);
        }
        work.run();
    }

    /** Cancels every pending run and refuses new ones. Calling it again does nothing. */
    public synchronized void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        for (Entry entry : trailing.values()) {
            entry.handle.cancel();
        }
        trailing.clear();
    }

    public synchronized boolean isStopped() {
        return stopped;
    }
}
