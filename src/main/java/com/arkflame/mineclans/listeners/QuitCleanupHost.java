package com.arkflame.mineclans.listeners;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.entity.Player;

/**
 * Everything a departing player's cleanup touches. The real implementation delegates to the
 * running plugin; tests substitute fakes so the cleanup order and exactly-once rule can be
 * checked without a server.
 */
public interface QuitCleanupHost {

    void stopBorders(Player player);

    void stopGlow(Player player);

    void cancelTeleport(Player player);

    void hideHolograms(Player player);

    void forgetLanguage(Player player);

    void forgetChatSpy(UUID playerId);

    /** Drops the player's radar toggle so departed players do not stay in the radar state map. */
    default void forgetRadar(UUID playerId) {
    }

    /** Drops the player's pending bank amount prompt, so a rejoin never accepts a stale chat line as a deposit. */
    void cancelBankPrompt(UUID playerId);

    /** True when the departing player has a faction in the in-memory cache. */
    boolean hasCachedFaction(UUID playerId);

    /** True when the cached faction of this player has a rally point set. */
    boolean hasRallyPoint(UUID playerId);

    void removeFakeBeacon(Player player);

    void removeFactionEffects(Player player);

    /** Saves the player's data without blocking the quit event. */
    CompletableFuture<?> saveOnQuit(UUID playerId);

    void reportSaveFailure(UUID playerId, Throwable error);
}
