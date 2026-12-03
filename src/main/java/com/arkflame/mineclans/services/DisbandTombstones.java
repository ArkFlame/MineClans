package com.arkflame.mineclans.services;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * Remembers clans that are being disbanded so late asynchronous writers cannot re-create their rows.
 *
 * <p>Writers never hold a lock while they do slow work. {@link #begin(UUID)} checks the mark and registers
 * the write as in flight under a brief per-clan stripe lock; the write then runs unlocked and closing the
 * returned ticket unregisters it. {@link #mark(UUID)} only sets the mark under that same brief lock, so it
 * never waits for a slow writer (a chest save retrying with backoff, a claim chunk write).
 *
 * <p>The disband path calls {@link #mark(UUID)} and then {@link #awaitWriters(UUID, long)}, which waits for
 * the writers that began before the mark to drain. Only then is the delete run, so a writer either finishes
 * before the delete (and the delete removes its row) or sees the mark and is skipped. Writers that begin
 * after the mark are skipped and must report their write as not stored.
 *
 * <p>Clan ids are random UUIDs and never reused, so a mark only needs to live long enough for stale writers
 * to drain; entries expire after {@link #DEFAULT_TTL_MILLIS}.
 */
public final class DisbandTombstones {
    static final long DEFAULT_TTL_MILLIS = TimeUnit.HOURS.toMillis(1);
    private static final int STRIPES = 64;

    private final Object[] stripes = new Object[STRIPES];
    private final Map<UUID, Long> marked = new ConcurrentHashMap<>();
    /** Guarded by the clan's stripe lock. Present only while at least one write is in flight. */
    private final Map<UUID, InFlight> inFlight = new ConcurrentHashMap<>();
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

    /** Writers in flight for one clan, plus the future that completes when they drain. */
    private static final class InFlight {
        int count;
        CompletableFuture<Void> drained;
    }

    /** Handle for a write admitted by {@link #begin(UUID)}. Close it exactly when the write is done. */
    public interface WriteTicket extends AutoCloseable {
        @Override
        void close();
    }

    private static final WriteTicket UNTRACKED = () -> { };

    private Object stripe(UUID id) {
        return stripes[(id.hashCode() & 0x7fffffff) % STRIPES];
    }

    /** Marks a clan as disbanding. Never waits for writers; call {@link #awaitWriters} before the delete. */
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
     * Admits a write for a clan that is not marked and registers it as in flight. Returns null when the clan
     * is disbanded and the write must be skipped. The check and the registration are atomic with respect to
     * {@link #mark(UUID)}; the caller runs its slow work outside any lock and closes the ticket afterwards.
     */
    public WriteTicket begin(UUID id) {
        if (id == null) {
            return UNTRACKED;
        }
        synchronized (stripe(id)) {
            if (isDisbanded(id)) {
                return null;
            }
            inFlight.computeIfAbsent(id, key -> new InFlight()).count++;
        }
        return () -> end(id);
    }

    private void end(UUID id) {
        CompletableFuture<Void> toComplete = null;
        synchronized (stripe(id)) {
            InFlight state = inFlight.get(id);
            if (state == null) {
                return;
            }
            state.count--;
            if (state.count <= 0) {
                inFlight.remove(id);
                toComplete = state.drained;
            }
        }
        if (toComplete != null) {
            toComplete.complete(null);
        }
    }

    /**
     * Runs {@code write} only while the clan is not marked. Returns false when the write was skipped.
     * The write itself runs without holding any lock.
     */
    public boolean writeIfLive(UUID id, Runnable write) {
        WriteTicket ticket = begin(id);
        if (ticket == null) {
            return false;
        }
        try {
            write.run();
        } finally {
            ticket.close();
        }
        return true;
    }

    /**
     * Waits until every write that began before the clan was marked has finished. Returns false when the
     * timeout expired first; the caller decides what to do (the disband logs it and continues). Call this
     * from a database thread, never from the server tick.
     */
    public boolean awaitWriters(UUID id, long timeoutMillis) {
        if (id == null) {
            return true;
        }
        CompletableFuture<Void> drained;
        synchronized (stripe(id)) {
            InFlight state = inFlight.get(id);
            if (state == null) {
                return true;
            }
            if (state.drained == null) {
                state.drained = new CompletableFuture<>();
            }
            drained = state.drained;
        }
        try {
            drained.get(timeoutMillis, TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException timeout) {
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException impossible) {
            return true;
        }
    }

    private void prune() {
        long now = clock.getAsLong();
        marked.entrySet().removeIf(entry -> now - entry.getValue() > ttlMillis);
    }
}
