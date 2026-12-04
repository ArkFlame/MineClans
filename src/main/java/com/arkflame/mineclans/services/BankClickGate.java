package com.arkflame.mineclans.services;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One deposit or withdraw in flight per player. A second menu click while the first is still reading the balance or
 * moving money is refused, so two quick clicks cannot both take the same percentage of the same balance. Holds no
 * plugin or server state, so it runs in unit tests.
 */
public final class BankClickGate {
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    /** Returns true when this caller now holds the player's bank slot; false when an attempt is already running. */
    public boolean tryBegin(UUID playerId) {
        return inFlight.add(playerId);
    }

    /** Releases the slot. Safe to call when nothing is held. */
    public void end(UUID playerId) {
        inFlight.remove(playerId);
    }

    public boolean isInFlight(UUID playerId) {
        return inFlight.contains(playerId);
    }
}
