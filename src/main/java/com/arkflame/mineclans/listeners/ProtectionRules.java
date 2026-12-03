package com.arkflame.mineclans.listeners;

import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.claims.ClaimRules;

/**
 * Pure protection decisions behind {@link ChunkProtectionListener}. Callers pass plain values (owners, relation,
 * flags, operator status) and get allow or deny back, so every relation and action cell can be tested without a
 * server. The listener stays a thin adapter that reads Bukkit state, calls these rules and cancels events.
 *
 * <p>Player policy: the owning clan and wilderness are allowed; allies, truce partners, neutral factions, enemies
 * and clanless players are denied, and so is every action on a claim another clan owns. Operators bypass all of it.
 * Server-wide toggles ({@code protections} in claim-flags.yml) turn the non-player rules off as a group.
 */
final class ProtectionRules {

    /** The actor's standing toward the owner of the cell being acted on. */
    enum Relation {
        /** The actor's own clan owns the cell. */
        OWN,
        ALLY,
        TRUCE,
        NEUTRAL,
        ENEMY,
        /** The cell is unclaimed. */
        WILDERNESS
    }

    /** Player actions the listener checks, each with the message key shown on denial. */
    enum Action {
        BREAK_BLOCKS("factions.action.break_blocks"),
        PLACE_BLOCKS("factions.action.place_blocks"),
        USE_BUCKETS("factions.action.use_buckets"),
        INTERACT_BLOCKS("factions.action.interact_blocks"),
        INTERACT_ENTITIES("factions.action.interact_entities"),
        DAMAGE_ENTITIES("factions.action.damage_entities"),
        ENTER_CLAIMS("factions.action.enter_claims");

        private final String reasonKey;

        Action(String reasonKey) {
            this.reasonKey = reasonKey;
        }

        String reasonKey() {
            return reasonKey;
        }
    }

    /** Entity classes whose interaction or damage is gated by a protection flag. */
    enum MobKind {
        ARMOR_STAND,
        ANIMAL,
        OTHER_LIVING,
        NON_LIVING
    }

    private ProtectionRules() {
    }

    /**
     * @param cellOwner the faction owning the cell, or null when unclaimed
     * @param actorFaction the actor's faction, or null when clanless
     * @param otherRelation standing toward a different owner (ALLY, TRUCE, NEUTRAL or ENEMY); null means NEUTRAL
     */
    static Relation relationOf(UUID cellOwner, UUID actorFaction, Relation otherRelation) {
        if (cellOwner == null) {
            return Relation.WILDERNESS;
        }
        if (cellOwner.equals(actorFaction)) {
            return Relation.OWN;
        }
        return otherRelation == null || otherRelation == Relation.OWN || otherRelation == Relation.WILDERNESS
                ? Relation.NEUTRAL : otherRelation;
    }

    /** True when a player with this standing may perform the action on a claimed or unclaimed cell. */
    static boolean playerMayAct(Relation relation, boolean actorOp) {
        if (actorOp) {
            return true;
        }
        switch (relation) {
            case OWN:
            case WILDERNESS:
                return true;
            case ALLY:
            case TRUCE:
            case NEUTRAL:
            case ENEMY:
            default:
                return false;
        }
    }

    /** Message key to show when {@link #playerMayAct} refuses the action. */
    static String reasonKey(Action action) {
        return action.reasonKey();
    }

    /** True when an entity of this kind is guarded, so an interaction or hit on it must be checked. */
    static boolean entityGuarded(MobKind kind, boolean protectAnimals, boolean protectArmorStands) {
        switch (kind) {
            case ARMOR_STAND:
                return protectArmorStands;
            case ANIMAL:
                return protectAnimals;
            case NON_LIVING:
                return true;
            case OTHER_LIVING:
            default:
                return false;
        }
    }

    /**
     * A non-player change inside a claimed cell (explosion damage, fire, mob trampling, hanging removal by mobs).
     * Wilderness cells are never protected by these rules.
     */
    static boolean claimedCellProtected(boolean flagEnabled, UUID cellOwner) {
        return flagEnabled && cellOwner != null;
    }

    /** Explosion filter: a block is removed from the blast list only when its cell is claimed and the flag is on. */
    static boolean explosionSpares(boolean protectExplosions, UUID cellOwner) {
        return claimedCellProtected(protectExplosions, cellOwner);
    }

    /**
     * Piston move. Blocked when the piston's owner differs from the owner of the head cell, or of any moved block or
     * of the cell each moved block is pushed into. The lists are parallel: {@code movedOwners.get(i)} owns the moved
     * block and {@code destinationOwners.get(i)} owns the cell it moves into.
     */
    static boolean pistonBlocked(boolean flagEnabled, UUID pistonOwner, UUID headOwner, List<UUID> movedOwners,
            List<UUID> destinationOwners) {
        if (!flagEnabled) {
            return false;
        }
        if (ClaimRules.isForeign(pistonOwner, headOwner)) {
            return true;
        }
        for (int i = 0; i < movedOwners.size(); i++) {
            if (ClaimRules.isForeign(pistonOwner, movedOwners.get(i))
                    || ClaimRules.isForeign(pistonOwner, destinationOwners.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Fluid flow. Blocked when the target cell belongs to a clan other than the source cell's owner. Flow out of a
     * claim into wilderness is allowed; flow from wilderness or another clan into a claim is not.
     */
    static boolean fluidBlocked(boolean flagEnabled, UUID fromOwner, UUID toOwner) {
        return flagEnabled && ClaimRules.isForeign(fromOwner, toOwner);
    }

    /** Item transfer by hopper or dispenser: both ends must share an owner (two wilderness cells count as shared). */
    static boolean transferBlocked(boolean flagEnabled, UUID sourceOwner, UUID destinationOwner) {
        return flagEnabled && !ClaimRules.sameOwner(sourceOwner, destinationOwner);
    }
}
