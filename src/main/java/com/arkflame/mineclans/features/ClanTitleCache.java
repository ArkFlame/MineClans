package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memory-only title state per clan. The placeholder and the info view read it on any thread. Loads run on the database
 * lane and are started at most once per clan: {@link #startLoad} says whether the caller should start one and hands
 * back a generation token, and {@link #finishLoad} or {@link #abortLoad} ends it with that token. A clan is "loaded"
 * once a title (or no title) is known, so a placeholder request never repeats the read.
 * <p>
 * {@link #forget} drops a clan, for example when it is disbanded, and bumps the clan's generation. A load or a grant
 * that was queued before the forget carries the old generation, so when it finally runs it is ignored instead of
 * writing a title back for a clan that no longer exists. Reads ({@link #get}) stay lock-free; every change is made
 * under the cache's monitor, so a token check and the write it guards are one step.
 * <p>
 * Every outstanding token is counted per clan: a handout from {@link #generation} or {@link #startLoad} adds one, and
 * the token's own {@link #finishLoad}, {@link #abortLoad} or {@link #put} gives it back. A generation entry exists only
 * while tokens are outstanding, so when the last one returns the entry is removed and the clan is back at generation 0
 * with no stale token able to match it. Clans that were never forgotten never get an entry at all.
 */
public final class ClanTitleCache {
    private final Map<UUID, String> titles = new ConcurrentHashMap<>();
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    /**
     * Bumped by {@link #forget} while tokens are outstanding. A clan with no entry is at generation 0. Guarded by this.
     */
    private final Map<UUID, Long> generations = new HashMap<>();
    /** Outstanding tokens per clan. An entry is removed when its count returns to zero. Guarded by this. */
    private final Map<UUID, Integer> holds = new HashMap<>();

    /** The cached title, or null when the clan has none or is not loaded yet. */
    public String get(UUID clanId) {
        return titles.get(clanId);
    }

    /**
     * The clan's current generation. Take it before queuing work that will write back with it, and give the token back
     * with {@link #put}, {@link #finishLoad} or {@link #abortLoad} using the same generation.
     */
    public synchronized long generation(UUID clanId) {
        hold(clanId);
        return currentGeneration(clanId);
    }

    /**
     * True when the clan's title is already known. Lock-free, so a placeholder read on the hit path never waits on the
     * monitor that guards loads.
     */
    public boolean isLoaded(UUID clanId) {
        return loaded.contains(clanId);
    }

    /** True only for the first caller while a clan is neither loaded nor already loading. */
    public boolean beginLoad(UUID clanId) {
        return startLoad(clanId) >= 0L;
    }

    /**
     * Like {@link #beginLoad}, but returns the generation the load belongs to, or -1 when the caller should not load.
     * The load must end with {@link #finishLoad} or {@link #abortLoad} using this same generation.
     */
    public synchronized long startLoad(UUID clanId) {
        if (loaded.contains(clanId) || !pending.add(clanId)) {
            return -1L;
        }
        hold(clanId);
        return currentGeneration(clanId);
    }

    /** Ends a load with the title the clan holds (null for none), if the clan was not forgotten meanwhile. */
    public boolean finishLoad(UUID clanId, long generation, String title) {
        synchronized (this) {
            boolean current = generation == currentGeneration(clanId);
            if (current) {
                pending.remove(clanId);
                putLocked(clanId, title);
            }
            release(clanId);
            return current;
        }
    }

    /** Ends the clan's pending load with the title it holds (null for none). */
    public void finishLoad(UUID clanId, String title) {
        synchronized (this) {
            if (pending.remove(clanId)) {
                release(clanId);
            }
            putLocked(clanId, title);
        }
    }

    /** Ends a load that failed, so a later request may try again. Ignored when the clan was forgotten meanwhile. */
    public synchronized void abortLoad(UUID clanId, long generation) {
        if (generation == currentGeneration(clanId)) {
            pending.remove(clanId);
        }
        release(clanId);
    }

    /** Ends a load that failed, so a later request may try again. */
    public synchronized void abortLoad(UUID clanId) {
        if (pending.remove(clanId)) {
            release(clanId);
        }
    }

    /**
     * Sets the title directly, for example after a grant, if the clan was not forgotten since {@code generation} was
     * taken. Returns false and changes nothing when it was. Gives the token back either way.
     */
    public synchronized boolean put(UUID clanId, long generation, String title) {
        boolean current = generation == currentGeneration(clanId);
        if (current) {
            putLocked(clanId, title);
        }
        release(clanId);
        return current;
    }

    /** Sets the title directly. Marks the clan as loaded. */
    public synchronized void put(UUID clanId, String title) {
        putLocked(clanId, title);
    }

    /** Drops everything known about a clan and invalidates loads still in flight. The next request loads it again. */
    public synchronized void forget(UUID clanId) {
        titles.remove(clanId);
        loaded.remove(clanId);
        pending.remove(clanId);
        if (holds.containsKey(clanId)) {
            generations.put(clanId, currentGeneration(clanId) + 1L);
        }
    }

    /** Number of clans whose generation is kept in memory. Test seam for the eviction rules. */
    public synchronized int trackedGenerations() {
        return generations.size();
    }

    private long currentGeneration(UUID clanId) {
        Long current = generations.get(clanId);
        return current == null ? 0L : current;
    }

    private void hold(UUID clanId) {
        holds.merge(clanId, 1, Integer::sum);
    }

    /** Gives one token back. Removes the generation entry when no token is left, so nothing stale can match it. */
    private void release(UUID clanId) {
        Integer count = holds.get(clanId);
        if (count == null) {
            return;
        }
        if (count <= 1) {
            holds.remove(clanId);
            generations.remove(clanId);
        } else {
            holds.put(clanId, count - 1);
        }
    }

    private void putLocked(UUID clanId, String title) {
        if (title == null) {
            titles.remove(clanId);
        } else {
            titles.put(clanId, title);
        }
        loaded.add(clanId);
    }
}
