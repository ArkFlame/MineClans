package com.arkflame.mineclans.events;

/**
 * Pure rules for the base-reveal event hint: which clans can be shown and how one hint line reads. No Bukkit types, so
 * the rules are testable without a server. The event preset, the action-bar and bossbar output, the hologram and the
 * {@code /f events bases} list are not built yet (see the changelog for what is left).
 */
public final class BaseRevealRules {
    private BaseRevealRules() {
    }

    /** A clan can be revealed only when it has set a home; a clan without one has nothing to point to. */
    public static boolean isRevealable(boolean hasHome) {
        return hasHome;
    }

    /** One hint line: the clan name and the distance to its home in whole blocks, rounded down, never negative. */
    public static String hintLine(String clanName, double distanceBlocks) {
        long blocks = (long) Math.max(0, Math.floor(distanceBlocks));
        return clanName + " home: " + blocks + " blocks";
    }
}
