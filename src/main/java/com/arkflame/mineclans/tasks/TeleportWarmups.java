package com.arkflame.mineclans.tasks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pending teleport warmups keyed by player. Pure bookkeeping with no Bukkit types: one entry per player (a new
 * schedule replaces the old one), and each due entry is handed out exactly once by {@link #takeDue}.
 *
 * @param <T> the warmup payload, which reports when it becomes due
 */
final class TeleportWarmups<T extends TeleportWarmups.Timed> {

    /** A payload that is due once {@link #dueAt()} is at or before the current time, in epoch milliseconds. */
    interface Timed {
        long dueAt();
    }

    private final Map<UUID, T> pending = new ConcurrentHashMap<>();

    /** Adds or replaces the player's warmup. The replaced warmup never runs. */
    void schedule(UUID playerId, T warmup) {
        pending.put(playerId, warmup);
    }

    /** Removes the player's warmup. @return the removed warmup, or null when none was pending */
    T cancel(UUID playerId) {
        return pending.remove(playerId);
    }

    T get(UUID playerId) {
        return pending.get(playerId);
    }

    boolean contains(UUID playerId) {
        return pending.containsKey(playerId);
    }

    /** Snapshot of the warmups that are still waiting; used for countdown sounds. */
    List<T> waiting(long now) {
        List<T> result = new ArrayList<>();
        for (T warmup : pending.values()) {
            if (now < warmup.dueAt()) {
                result.add(warmup);
            }
        }
        return result;
    }

    /**
     * Removes and returns every warmup due at or before {@code now}. A removal succeeds for one caller only, so a
     * warmup is returned once even when the tick runs again before the performer does.
     */
    List<T> takeDue(long now) {
        List<T> due = new ArrayList<>();
        for (Map.Entry<UUID, T> entry : pending.entrySet()) {
            T warmup = entry.getValue();
            if (now >= warmup.dueAt() && pending.remove(entry.getKey(), warmup)) {
                due.add(warmup);
            }
        }
        return due;
    }

    void clear() {
        pending.clear();
    }

    int size() {
        return pending.size();
    }
}
