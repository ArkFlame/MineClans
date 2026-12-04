package com.arkflame.mineclans.listeners;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Per-player cooldown for protection denial messages, so a player who keeps bumping a claim sees one notice per window
 * instead of a flood. Entries are dropped when the player quits. Safe to call from any thread.
 */
final class ProtectionMessageThrottle {

    static final long COOLDOWN_MS = 5000; // 5 seconds

    private final LongSupplier clock;
    private final Map<UUID, Long> lastMessageAt = new ConcurrentHashMap<>();

    ProtectionMessageThrottle(LongSupplier clock) {
        this.clock = clock;
    }

    /** Claims the player's message cooldown slot; false while the previous message is still in its window. */
    boolean takeSlot(UUID playerId) {
        long now = clock.getAsLong();
        Long lastMessage = lastMessageAt.get(playerId);
        if (lastMessage != null && now - lastMessage < COOLDOWN_MS) {
            return false;
        }
        lastMessageAt.put(playerId, now);
        return true;
    }

    /** Forgets a player's cooldown, typically on quit. */
    void forget(UUID playerId) {
        lastMessageAt.remove(playerId);
    }

    /** Forgets every cooldown, when the listener stops handling events (claims disabled mid-session). */
    void clear() {
        lastMessageAt.clear();
    }
}
