package com.arkflame.mineclans.features;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers when a player's clan MOTD was last shown on join, so a quick rejoin does not repeat it.
 *
 * <p>The map is bounded two ways: a join drops every record whose window has passed, and a hard cap evicts the oldest
 * record when the map is full. Quit drops the player's record once its window has passed; a record still inside the
 * window stays, so a rejoin is throttled. The clock is injected so the windows are tested without waiting.
 */
public final class MotdJoinThrottle {

    /** Source of the current time in milliseconds. */
    public interface Clock {
        long nowMillis();
    }

    /** Most players whose records are kept at once. Records inside the window are never dropped early past this. */
    public static final int MAX_TRACKED = 4096;

    private final Clock clock;
    private final Map<UUID, Long> shownAt = new ConcurrentHashMap<>();

    public MotdJoinThrottle(Clock clock) {
        this.clock = clock;
    }

    /** The production throttle, reading the system clock. */
    public static MotdJoinThrottle system() {
        return new MotdJoinThrottle(System::currentTimeMillis);
    }

    /**
     * Whether the MOTD may be shown now. Returns false, and records nothing, while the player is still inside the
     * window. Returns true and records the show time otherwise. A window of zero or less never throttles.
     */
    public synchronized boolean tryShow(UUID playerId, long windowMillis) {
        if (windowMillis <= 0L) {
            return true;
        }
        long now = clock.nowMillis();
        sweepExpired(now, windowMillis);
        Long last = shownAt.get(playerId);
        if (last != null && now - last < windowMillis) {
            return false;
        }
        if (!shownAt.containsKey(playerId) && shownAt.size() >= MAX_TRACKED) {
            evictOldest();
        }
        shownAt.put(playerId, now);
        return true;
    }

    /** Called on quit: drops the record if its window has already passed. */
    public synchronized void onQuit(UUID playerId, long windowMillis) {
        long now = clock.nowMillis();
        shownAt.computeIfPresent(playerId, (id, last) -> windowMillis <= 0L || now - last >= windowMillis ? null : last);
    }

    /** Number of players currently remembered. */
    public synchronized int size() {
        return shownAt.size();
    }

    private void sweepExpired(long now, long windowMillis) {
        Iterator<Map.Entry<UUID, Long>> entries = shownAt.entrySet().iterator();
        while (entries.hasNext()) {
            if (now - entries.next().getValue() >= windowMillis) {
                entries.remove();
            }
        }
    }

    private void evictOldest() {
        UUID oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Map.Entry<UUID, Long> entry : shownAt.entrySet()) {
            if (entry.getValue() < oldestAt) {
                oldestAt = entry.getValue();
                oldest = entry.getKey();
            }
        }
        if (oldest != null) {
            shownAt.remove(oldest);
        }
    }
}
