package com.arkflame.mineclans.managers;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The set of staff members who are spying on faction and alliance chat. Pure: no Bukkit types, so the rules are tested
 * on the host. {@link ChatSpyManager} owns one instance and wires it to the server.
 */
final class ChatSpyState {

    private final Set<UUID> spies = ConcurrentHashMap.newKeySet();

    boolean isSpying(UUID playerId) {
        return spies.contains(playerId);
    }

    /** Flips the spy state. Returns true if the player is now spying. */
    boolean toggle(UUID playerId) {
        if (spies.add(playerId)) {
            return true;
        }
        spies.remove(playerId);
        return false;
    }

    /**
     * Ends a player's spying when they leave the server. Spying is a session toggle, so a rejoin starts with it off.
     * Without this the set kept every staff member who quit while spying.
     */
    void forget(UUID playerId) {
        spies.remove(playerId);
    }

    boolean isEmpty() {
        return spies.isEmpty();
    }
}
