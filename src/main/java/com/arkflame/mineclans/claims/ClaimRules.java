package com.arkflame.mineclans.claims;

import java.util.UUID;

import com.arkflame.mineclans.api.results.ClaimResult;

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
        return canOverclaim(power, claimCount, claimsRule, true);
    }

    /**
     * Overclaim check with the power switch. With {@code powerEnabled} false power plays no part in raids,
     * so no faction is raidable at all.
     */
    public static boolean canOverclaim(double power, int claimCount, boolean claimsRule, boolean powerEnabled) {
        if (!powerEnabled) {
            return false;
        }
        if (!claimsRule) {
            return power < 0;
        }
        return power < Math.max(0, claimCount);
    }

    /** Power lost per death. Negative, zero or non-finite configuration means no loss. */
    public static double sanitizedDeathLoss(double configured) {
        return sanitizedDeathLoss(configured, true);
    }

    /** Power lost per death with the power switch: a disabled power system never takes power on death. */
    public static double sanitizedDeathLoss(double configured, boolean powerEnabled) {
        if (!powerEnabled) {
            return 0D;
        }
        return Double.isFinite(configured) && configured > 0 ? configured : 0D;
    }

    /**
     * Decides whether a faction may claim one chunk. Pure: the caller reads the faction, the chunk owner
     * and the adjacency from the stores and passes the answers in. The first failing check wins, in this order:
     * <ol>
     * <li>the claiming faction is not loaded: {@code FACTION_NOT_FOUND}</li>
     * <li>the chunk already belongs to the claiming faction: {@code ALREADY_CLAIMED}, even at the limit</li>
     * <li>the faction already holds {@code claimed >= limit} chunks: {@code CLAIM_LIMIT_REACHED}</li>
     * <li>the chunk is unclaimed: {@code SUCCESS}</li>
     * <li>the chunk owner is not loaded: {@code CHUNK_FACTION_GONE} (still a success when applied)</li>
     * <li>no neighbouring chunk belongs to the claiming faction: {@code NO_ADJACENT_CLAIM}</li>
     * <li>the chunk owner is not raidable: {@code NOT_RAIDABLE}</li>
     * <li>otherwise {@code SUCCESS}: an overclaim of a raidable faction</li>
     * </ol>
     *
     * @param claimerExists the claiming faction is loaded
     * @param claimer the claiming faction id
     * @param chunkOwner the faction holding the chunk, or null when unclaimed
     * @param chunkOwnerExists the chunk owner is loaded (ignored when the chunk is unclaimed)
     * @param claimed chunks the claiming faction already holds
     * @param limit the claiming faction's chunk limit
     * @param adjacentToOwnClaim one of the eight neighbouring chunks belongs to the claiming faction
     * @param chunkOwnerRaidable the chunk owner may be overclaimed
     */
    public static ClaimResult decideClaim(boolean claimerExists, UUID claimer, UUID chunkOwner,
            boolean chunkOwnerExists, int claimed, int limit, boolean adjacentToOwnClaim,
            boolean chunkOwnerRaidable) {
        if (!claimerExists || claimer == null) {
            return ClaimResult.FACTION_NOT_FOUND;
        }
        if (claimer.equals(chunkOwner)) {
            return ClaimResult.ALREADY_CLAIMED;
        }
        if (claimed >= limit) {
            return ClaimResult.CLAIM_LIMIT_REACHED;
        }
        if (chunkOwner == null) {
            return ClaimResult.SUCCESS;
        }
        if (!chunkOwnerExists) {
            return ClaimResult.CHUNK_FACTION_GONE;
        }
        if (!adjacentToOwnClaim) {
            return ClaimResult.NO_ADJACENT_CLAIM;
        }
        if (!chunkOwnerRaidable) {
            return ClaimResult.NOT_RAIDABLE;
        }
        return ClaimResult.SUCCESS;
    }
}
