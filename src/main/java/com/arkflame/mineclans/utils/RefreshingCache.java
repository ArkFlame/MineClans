package com.arkflame.mineclans.utils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Bounded TTL cache with single-flight refresh.
 *
 * <ul>
 * <li>A fresh entry is returned without loading.</li>
 * <li>A stale entry is returned at once and one background refresh starts, so the caller never waits on the loader.</li>
 * <li>Concurrent requests for the same key share one in-flight load (many requests => one refresh).</li>
 * <li>Failed loads are not cached; the next request loads again.</li>
 * <li>At most {@code maxEntries} keys are kept (least recently used is evicted).</li>
 * </ul>
 *
 * The loader runs wherever {@code async} schedules it; this class never blocks.
 */
public final class RefreshingCache<K, V> {
    /** Source of the current time in milliseconds. */
    public interface Clock {
        long nowMillis();
    }

    private static final class Entry<V> {
        final V value;
        final long loadedAt;

        Entry(V value, long loadedAt) {
            this.value = value;
            this.loadedAt = loadedAt;
        }
    }

    private final long ttlMillis;
    private final int maxEntries;
    private final Clock clock;
    private final Map<K, Entry<V>> entries;
    private final Map<K, CompletableFuture<V>> inFlight = new LinkedHashMap<>();

    public RefreshingCache(long ttlMillis, int maxEntries, Clock clock) {
        if (ttlMillis < 0 || maxEntries < 1) {
            throw new IllegalArgumentException("ttl must be >= 0 and maxEntries >= 1");
        }
        this.ttlMillis = ttlMillis;
        this.maxEntries = maxEntries;
        this.clock = clock;
        this.entries = new LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, RefreshingCache.Entry<V>> eldest) {
                return size() > RefreshingCache.this.maxEntries;
            }
        };
    }

    /**
     * Returns the value for {@code key}. Never runs {@code loader} on the calling thread unless
     * {@code async} does so; with a cached value the returned future is already complete.
     */
    public CompletableFuture<V> get(K key, Callable<V> loader, Function<Callable<V>, CompletableFuture<V>> async) {
        synchronized (this) {
            Entry<V> entry = entries.get(key);
            if (entry != null) {
                if (clock.nowMillis() - entry.loadedAt >= ttlMillis) {
                    startLoadIfIdle(key, loader, async);
                }
                return CompletableFuture.completedFuture(entry.value);
            }
            CompletableFuture<V> pending = inFlight.get(key);
            return pending != null ? pending : startLoad(key, loader, async);
        }
    }

    /** Drops every entry; in-flight loads still complete but their results are not stored. */
    public synchronized void clear() {
        entries.clear();
    }

    /** Number of stored keys; never more than {@code maxEntries}. */
    public synchronized int size() {
        return entries.size();
    }

    private void startLoadIfIdle(K key, Callable<V> loader, Function<Callable<V>, CompletableFuture<V>> async) {
        if (!inFlight.containsKey(key)) {
            startLoad(key, loader, async);
        }
    }

    /** Must be called while holding the lock. */
    private CompletableFuture<V> startLoad(K key, Callable<V> loader, Function<Callable<V>, CompletableFuture<V>> async) {
        CompletableFuture<V> load = async.apply(loader);
        inFlight.put(key, load);
        // Registered after put, so a load that completes at once still removes its own in-flight entry.
        load.whenComplete((value, error) -> {
            synchronized (this) {
                inFlight.remove(key, load);
                if (error == null && value != null) {
                    entries.put(key, new Entry<>(value, clock.nowMillis()));
                }
            }
        });
        return load;
    }
}
