package com.arkflame.mineclans.features;

/**
 * Pure rule for respawn-home: a player who dies respawns at the clan home only when the feature is on, the player has
 * no bed or respawn anchor of their own, the clan has a home on this server and that home's world is loaded. Every
 * other case keeps the server's normal respawn.
 */
public final class RespawnHomeRules {
    private RespawnHomeRules() {
    }

    public static boolean useClanHome(boolean enabled, boolean ownSpawnPoint, boolean hasHome,
            boolean homeOnThisServer, boolean worldLoaded) {
        return enabled && !ownSpawnPoint && hasHome && homeOnThisServer && worldLoaded;
    }
}
