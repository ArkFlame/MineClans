package com.arkflame.mineclans.tasks;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.arkflame.mineclans.utils.DurationFormat;

/**
 * In-memory playtime state for {@link PlaytimeTracker}, kept free of Bukkit and the database so the
 * merge rules can be tested directly. Three amounts make up a player's total:
 * <ul>
 * <li>{@code stored}: the persisted total, once loaded;</li>
 * <li>{@code inFlight}: whole seconds taken from pending and handed to a write that has not finished;</li>
 * <li>{@code pending}: milliseconds credited to a session but not yet taken for a write.</li>
 * </ul>
 * Every method is synchronized on this ledger, so a load and a write that race each other always leave
 * the cached total equal to what the database holds plus the unwritten time.
 */
public final class PlaytimeLedger {
    private final Map<UUID, Long> stored = new HashMap<>();
    private final Map<UUID, Long> pendingMillis = new HashMap<>();
    private final Map<UUID, Long> inFlight = new HashMap<>();

    /** Adds elapsed session time to the pending amount. */
    public synchronized void credit(UUID id, long millis) {
        if (millis > 0L) {
            pendingMillis.merge(id, millis, Long::sum);
        }
    }

    /** Players with credited time that has not been taken for a write yet. */
    public synchronized Set<UUID> pendingPlayers() {
        return new HashSet<>(pendingMillis.keySet());
    }

    /** Persisted total, or null while it is still loading. */
    public synchronized Long storedSeconds(UUID id) {
        return stored.get(id);
    }

    public synchronized boolean isLoaded(UUID id) {
        return stored.containsKey(id);
    }

    /**
     * Installs the total read from the database. Writes are serialized with reads by the tracker, so the
     * value already includes every write that finished before the read. An existing value wins.
     */
    public synchronized void loaded(UUID id, long databaseSeconds) {
        stored.putIfAbsent(id, databaseSeconds);
    }

    /** Seconds that are credited but not yet in the database: pending plus those handed to a write. */
    public synchronized long unwrittenSeconds(UUID id) {
        return DurationFormat.wholeSeconds(pendingMillis.getOrDefault(id, 0L)) + inFlight.getOrDefault(id, 0L);
    }

    /**
     * The total shown to players: stored plus unwritten, where {@code openSessionSeconds} is the time of the
     * running session that is not credited yet. Returns null while the stored total is loading.
     */
    public synchronized Long total(UUID id, long openSessionSeconds) {
        Long base = stored.get(id);
        if (base == null) {
            return null;
        }
        return base + unwrittenSeconds(id) + Math.max(0L, openSessionSeconds);
    }

    /**
     * Moves the whole seconds out of pending into in-flight and returns them. The remainder stays pending.
     * Returns 0 when less than a second is pending.
     */
    public synchronized long takeWholeSeconds(UUID id) {
        long millis = pendingMillis.getOrDefault(id, 0L);
        long seconds = DurationFormat.wholeSeconds(millis);
        if (seconds <= 0L) {
            return 0L;
        }
        long remainder = millis - seconds * 1000L;
        if (remainder > 0L) {
            pendingMillis.put(id, remainder);
        } else {
            pendingMillis.remove(id);
        }
        inFlight.merge(id, seconds, Long::sum);
        return seconds;
    }

    /**
     * A write of {@code seconds} reached the database. The stored total follows it when loaded. An offline
     * player's cached total is dropped, so quit players do not pile up for the whole uptime.
     */
    public synchronized void completeWrite(UUID id, long seconds, boolean online) {
        releaseInFlight(id, seconds);
        if (stored.containsKey(id)) {
            stored.merge(id, seconds, Long::sum);
        }
        if (!online) {
            stored.remove(id);
        }
    }

    /**
     * Called after a player quits and their remaining time was handed to a write (or there was none). When
     * nothing is in flight, the cached total of the offline player is dropped and any sub-second leftover is
     * forgotten, so a player who quit with no whole second to write does not keep an entry for the whole uptime.
     */
    public synchronized void forgetOffline(UUID id) {
        if (inFlight.containsKey(id)) {
            return;
        }
        if (DurationFormat.wholeSeconds(pendingMillis.getOrDefault(id, 0L)) > 0L) {
            return;
        }
        pendingMillis.remove(id);
        stored.remove(id);
    }

    /** A write failed: the seconds go back to pending so the next flush retries them. */
    public synchronized void restore(UUID id, long seconds) {
        releaseInFlight(id, seconds);
        pendingMillis.merge(id, seconds * 1000L, Long::sum);
    }

    private void releaseInFlight(UUID id, long seconds) {
        long left = inFlight.getOrDefault(id, 0L) - seconds;
        if (left > 0L) {
            inFlight.put(id, left);
        } else {
            inFlight.remove(id);
        }
    }
}
