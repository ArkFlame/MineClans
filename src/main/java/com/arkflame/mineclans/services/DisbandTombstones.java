package com.arkflame.mineclans.services;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Remembers clans that are being disbanded so late asynchronous writers cannot re-create their rows.
 *
 * <p>The disband path calls {@link #mark(UUID)} before its delete is queued. Every writer that runs
 * later on a database thread goes through {@link #writeIfLive(UUID, Runnable)}, which checks the mark
 * and performs the write under the same per-clan stripe lock that {@link #mark(UUID)} takes. So a
 * writer either finishes before the mark (and the delete that follows removes its row) or sees the
 * mark and skips the write. Clan ids are random UUIDs and never reused, so a mark only needs to live
 * long enough for stale writers to drain; entries expire after {@link #DEFAULT_TTL_MILLIS}.
 */
public final class DisbandTombstones {
    static final long DEFAULT_TTL_MILLIS = TimeUnit.HOURS.toMillis(1);
    private static final int STRIPES = 64;

    private final Object[] stripes = new Object[STRIPES];
    private final Map<UUID, Long> marked = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private final long ttlMillis;

    public DisbandTombstones() {
        this(System::currentTimeMillis, DEFAULT_TTL_MILLIS);
    }

    DisbandTombstones(LongSupplier clock, long ttlMillis) {
        this.clock = clock;
        this.ttlMillis = ttlMillis;
        for (int i = 0; i < STRIPES; i++) {
            stripes[i] = new Object();
        }
    }

    private Object stripe(UUID id) {
        return stripes[(id.hashCode() & 0x7fffffff) % STRIPES];
    }

    /** Marks a clan as disbanding. Call before the delete is queued; ordering against writers is guaranteed. */
    public void mark(UUID id) {
        if (id == null) {
            return;
        }
        synchronized (stripe(id)) {
            marked.put(id, clock.getAsLong());
        }
        prune();
    }

    /** Removes a mark, used when the disband did not happen (for example the delete failed). */
    public void unmark(UUID id) {
        if (id == null) {
            return;
        }
        synchronized (stripe(id)) {
            marked.remove(id);
        }
    }

    public boolean isDisbanded(UUID id) {
        if (id == null) {
            return false;
        }
        Long at = marked.get(id);
        if (at == null) {
            return false;
        }
        if (clock.getAsLong() - at > ttlMillis) {
            marked.remove(id, at);
            return false;
        }
        return true;
    }

    /**
     * Runs {@code write} only while the clan is not marked. Returns false when the write was skipped.
     * The check and the write are atomic with respect to {@link #mark(UUID)} for the same clan.
     */
    public boolean writeIfLive(UUID id, Runnable write) {
        if (id == null) {
            write.run();
            return true;
        }
        synchronized (stripe(id)) {
            if (isDisbanded(id)) {
                return false;
            }
            write.run();
            return true;
        }
    }

    private void prune() {
        long now = clock.getAsLong();
        marked.entrySet().removeIf(entry -> now - entry.getValue() > ttlMillis);
    }
}
