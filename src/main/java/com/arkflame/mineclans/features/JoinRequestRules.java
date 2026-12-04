package com.arkflame.mineclans.features;

import com.arkflame.mineclans.enums.Rank;

/**
 * Pure rules for join requests to a closed clan. No Bukkit or database calls, so the order of the checks is tested
 * directly. The checks run in this order: already in a clan, open clan (use /f join), banned, already pending, full.
 */
public final class JoinRequestRules {

    /** The outcome of asking to join. Only {@link #ALLOWED} stores a request. */
    public enum Decision {
        ALLOWED, ALREADY_IN_CLAN, CLAN_OPEN, BANNED, ALREADY_PENDING, FULL
    }

    private JoinRequestRules() {
    }

    /**
     * @param inClan the player already belongs to a clan
     * @param clanOpen the target clan accepts anyone, so the player should use /f join
     * @param banned the player is banned from the target clan
     * @param alreadyPending the player already has a pending request to the target clan
     * @param pendingCount pending requests the target clan holds now
     * @param maxPending the most pending requests a clan keeps at once
     */
    public static Decision decideRequest(boolean inClan, boolean clanOpen, boolean banned, boolean alreadyPending,
            int pendingCount, int maxPending) {
        if (inClan) {
            return Decision.ALREADY_IN_CLAN;
        }
        if (clanOpen) {
            return Decision.CLAN_OPEN;
        }
        if (banned) {
            return Decision.BANNED;
        }
        if (alreadyPending) {
            return Decision.ALREADY_PENDING;
        }
        if (pendingCount >= maxPending) {
            return Decision.FULL;
        }
        return Decision.ALLOWED;
    }

    /** Moderators and above accept or deny requests, the same bar as /f ban. */
    public static boolean canReview(Rank rank) {
        return rank != null && !rank.isLowerThan(Rank.MODERATOR);
    }

    /** A configured cap below one would refuse every request, so it is raised to one. */
    public static int clampCap(int configured) {
        return Math.max(1, configured);
    }
}
