package com.arkflame.mineclans.claims;

import java.util.UUID;

/**
 * Pure claim rules shared by the protection listeners and the overclaim check.
 * Kept free of Bukkit and server state so they can be unit tested directly.
 */
public final class ClaimRules {

    private ClaimRules() {
    }

    /**
     * True when a cell owned by {@code cellOwner} belongs to a faction other than
     * the actor's. Unclaimed cells (null owner) are never foreign.
     */
    public static boolean isForeign(UUID actorOwner, UUID cellOwner) {
        return cellOwner != null && !cellOwner.equals(actorOwner);
    }

    /**
     * Item transfers (hoppers, dispensers) are allowed only between cells with the
     * same owner. Two unclaimed cells count as the same owner.
     */
    public static boolean sameOwner(UUID a, UUID b) {
        return a == null ? b == null : a.equals(b);
    }

    /**
     * Overclaim check. The default rule is the original one: a faction can be raided
     * when its power is negative. The claims rule raids when power is below the number
     * of chunks the faction holds, so over-extended factions become vulnerable.
     */
    public static boolean canOverclaim(double power, int claimCount, boolean claimsRule) {
        if (!claimsRule) {
            return power < 0;
        }
        return power < Math.max(0, claimCount);
    }

    /** Power lost per death. Negative, zero or non-finite configuration means no loss. */
    public static double sanitizedDeathLoss(double configured) {
        return Double.isFinite(configured) && configured > 0 ? configured : 0D;
    }
}
