package com.arkflame.mineclans.listeners;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.claims.ClaimRules;
import com.arkflame.mineclans.enums.RelationType;

/**
 * Pure protection decisions behind {@link ChunkProtectionListener}. Callers pass plain values (owners, relation,
 * flags, operator status) and get allow or deny back, so every relation and action cell can be tested without a
 * server. The listener stays a thin adapter that reads Bukkit state, calls these rules and cancels events.
 *
 * <p>Player policy: the owning clan and wilderness are allowed; allies, truce partners, neutral factions, enemies
 * and clanless players are denied, and so is every action on a claim another clan owns. Operators bypass all of it.
 * Allies and truce partners can be granted single capabilities (build, break, interact, container-access) through
 * {@link Grants}, which the listener reads from {@code protection.yml}. Every grant defaults to off. Server-wide
 * toggles ({@code protections} in claim-flags.yml) turn the non-player rules off as a group.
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
        ENTER_CLAIMS("factions.action.enter_claims"),
        USE_VEHICLES("factions.action.use_vehicles");

        private final String reasonKey;

        Action(String reasonKey) {
            this.reasonKey = reasonKey;
        }

        String reasonKey() {
            return reasonKey;
        }
    }

    /** The capabilities an owner can grant to allies and truce partners, one switch each in protection.yml. */
    enum Capability {
        BUILD("build"),
        BREAK("break"),
        INTERACT("interact"),
        CONTAINER("container-access");

        private final String configKey;

        Capability(String configKey) {
            this.configKey = configKey;
        }

        String configKey() {
            return configKey;
        }
    }

    /** The outcome of one player action on one claimed or unclaimed cell. */
    enum Verdict {
        ALLOW,
        DENY,
        /** Denied because the actor's clan is not cached yet; the lookup is warming up, so the player should retry. */
        DENY_LOADING
    }

    /**
     * One actor's per-player trust in one owner's claims. {@code actions} lists the capabilities trust covers (from
     * trust.yml). {@code trusted} is true or false once the owner's trust list is in memory, and null while it is still
     * loading, which denies with a retry message instead of guessing.
     */
    static final class Trust {
        static final Trust OFF = new Trust(EnumSet.noneOf(Capability.class), Boolean.FALSE);

        final EnumSet<Capability> actions;
        final Boolean trusted;

        private Trust(EnumSet<Capability> actions, Boolean trusted) {
            this.actions = actions;
            this.trusted = trusted;
        }

        static Trust of(EnumSet<Capability> actions, Boolean trusted) {
            if (actions == null || actions.isEmpty()) {
                return OFF;
            }
            return new Trust(EnumSet.copyOf(actions), trusted);
        }

        /**
         * The three possible trust states for one action set, built once per config load so the per-event path
         * picks an instance instead of copying the action set. Index with {@link #state}.
         */
        static Trust[] states(EnumSet<Capability> actions) {
            return new Trust[] { of(actions, null), of(actions, Boolean.FALSE), of(actions, Boolean.TRUE) };
        }

        /** The precomputed instance from {@link #states} for one trust answer (null means still loading). */
        static Trust state(Trust[] states, Boolean trusted) {
            return states[trusted == null ? 0 : (trusted ? 2 : 1)];
        }

        /** True when a trust grant can open this capability at all. */
        boolean covers(Capability capability) {
            return capability != null && actions.contains(capability);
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
     * Immutable per-relation capability switches for allies and truce partners. Neutral, enemy, own and wilderness
     * standings have no grants: {@link Builder#grant} refuses them, so a typo in the config cannot widen enemies.
     */
    static final class Grants {
        static final Grants NONE = new Builder().build();

        private final EnumSet<Capability> ally;
        private final EnumSet<Capability> truce;

        private Grants(EnumSet<Capability> ally, EnumSet<Capability> truce) {
            this.ally = ally;
            this.truce = truce;
        }

        static Builder builder() {
            return new Builder();
        }

        /** True when the owner granted this capability to this relation. Only ALLY and TRUCE can hold grants. */
        boolean allows(Relation relation, Capability capability) {
            if (capability == null) {
                return false;
            }
            switch (relation) {
                case ALLY:
                    return ally.contains(capability);
                case TRUCE:
                    return truce.contains(capability);
                default:
                    return false;
            }
        }

        static final class Builder {
            private final EnumSet<Capability> ally = EnumSet.noneOf(Capability.class);
            private final EnumSet<Capability> truce = EnumSet.noneOf(Capability.class);

            /**
             * @throws IllegalArgumentException when the relation is not ALLY or TRUCE
             */
            Builder grant(Relation relation, Capability capability, boolean granted) {
                EnumSet<Capability> target = setFor(relation);
                if (granted) {
                    target.add(capability);
                } else {
                    target.remove(capability);
                }
                return this;
            }

            Grants build() {
                return new Grants(EnumSet.copyOf(ally), EnumSet.copyOf(truce));
            }

            private EnumSet<Capability> setFor(Relation relation) {
                if (relation == Relation.ALLY) {
                    return ally;
                }
                if (relation == Relation.TRUCE) {
                    return truce;
                }
                throw new IllegalArgumentException("only ally and truce can hold grants, not " + relation);
            }
        }
    }

    /**
     * A dispenser-fired projectile (arrow, snowball, egg and similar) hitting a switchable block. An unclaimed target
     * is always allowed. A claimed target is allowed only when the dispenser sits in the same owner's claim; a
     * dispenser in wilderness, in another clan's claim, or with an unknown owner (null) is denied.
     *
     * @param dispenserOwner the faction owning the dispenser's chunk, or null when unclaimed or unknown
     * @param targetOwner the faction owning the hit block's chunk, or null when unclaimed
     */
    static boolean dispenserMayFire(UUID dispenserOwner, UUID targetOwner) {
        if (targetOwner == null) {
            return true;
        }
        return targetOwner.equals(dispenserOwner);
    }

    /**
     * Dispenser-fired projectile rule tied to the {@code dispensers} switch in claim-flags.yml. With the switch off
     * every projectile is allowed, exactly as the item-transfer rule behaves; with it on, {@link #dispenserMayFire}
     * decides.
     *
     * @param flagEnabled the {@code protections.dispensers} switch
     */
    static boolean dispenserProjectileMayFire(boolean flagEnabled, UUID dispenserOwner, UUID targetOwner) {
        return !flagEnabled || dispenserMayFire(dispenserOwner, targetOwner);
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

    /**
     * Like {@link #playerMayAct(Relation, boolean)}, plus the owner's grants: an ally or truce partner passes when the
     * capability for this action is granted to that relation. A null capability (action never grantable) adds nothing.
     */
    static boolean playerMayAct(Relation relation, boolean actorOp, Capability capability, Grants grants) {
        if (playerMayAct(relation, actorOp)) {
            return true;
        }
        return grants != null && grants.allows(relation, capability);
    }

    /**
     * The grantable capability an action needs, or null when no grant can cover it (damaging entities and entering
     * claims stay closed to allies and truce partners). {@code container} is true when the interacted block is a
     * container such as a chest, barrel or hopper.
     */
    static Capability capabilityOf(Action action, boolean container) {
        switch (action) {
            case BREAK_BLOCKS:
                return Capability.BREAK;
            case PLACE_BLOCKS:
            case USE_BUCKETS:
                return Capability.BUILD;
            case INTERACT_BLOCKS:
                return container ? Capability.CONTAINER : Capability.INTERACT;
            case INTERACT_ENTITIES:
            case USE_VEHICLES:
                return Capability.INTERACT;
            case DAMAGE_ENTITIES:
            case ENTER_CLAIMS:
            default:
                return null;
        }
    }

    /** The protection.yml path for one relation and capability, for example {@code ally.container-access}. */
    static String configPath(Relation relation, Capability capability) {
        return (relation == Relation.ALLY ? "ally" : "truce") + "." + capability.configKey();
    }

    /**
     * The standing an actor's clan has toward another clan, as the protection rules see it. A null or neutral
     * relation, and anything that is not ally or truce or enemy, is NEUTRAL.
     */
    static Relation standingOf(RelationType toOwner) {
        if (toOwner == null) {
            return Relation.NEUTRAL;
        }
        switch (toOwner) {
            case ALLY:
                return Relation.ALLY;
            case TRUCE:
                return Relation.TRUCE;
            case ENEMY:
                return Relation.ENEMY;
            case NEUTRAL:
            case SAME_FACTION:
            default:
                return Relation.NEUTRAL;
        }
    }

    /**
     * The full decision for a player action on a cell. Operators and wilderness need no lookup. A cell owned by
     * another clan is denied while the actor's clan is not cached yet, because a guess could let an outsider act;
     * the caller then warms the cache and tells the player to retry.
     *
     * @param cellOwner the clan owning the cell, or null when unclaimed
     * @param actorFaction the actor's clan, or null when clanless; ignored while {@code membershipCached} is false
     * @param standing the actor's clan's relation toward {@code cellOwner} (ALLY, TRUCE, ENEMY or NEUTRAL)
     * @param membershipCached whether the actor's clan membership is in memory
     */
    static Verdict playerVerdict(UUID cellOwner, UUID actorFaction, Relation standing, boolean membershipCached,
            boolean actorOp, Capability capability, Grants grants) {
        return playerVerdict(cellOwner, actorFaction, standing, membershipCached, actorOp, capability, grants,
                Trust.OFF);
    }

    /**
     * Like the four-argument form, plus the owner's per-player trust. Trust is checked after the relation: a clan
     * member or an ally or truce grant that already passes is allowed without it, and an ENEMY standing is never
     * trusted (the trust check is skipped, so a stale trust row cannot widen an enemy). Trust that is still loading
     * denies with {@link Verdict#DENY_LOADING} only when the action is one trust covers.
     */
    static Verdict playerVerdict(UUID cellOwner, UUID actorFaction, Relation standing, boolean membershipCached,
            boolean actorOp, Capability capability, Grants grants, Trust trust) {
        if (cellOwner == null || actorOp) {
            return Verdict.ALLOW;
        }
        if (!membershipCached) {
            return Verdict.DENY_LOADING;
        }
        Relation relation = relationOf(cellOwner, actorFaction, standing);
        if (playerMayAct(relation, false, capability, grants)) {
            return Verdict.ALLOW;
        }
        Trust gate = trust == null ? Trust.OFF : trust;
        if (relation != Relation.ENEMY && gate.covers(capability)) {
            if (gate.trusted == null) {
                return Verdict.DENY_LOADING;
            }
            if (gate.trusted) {
                return Verdict.ALLOW;
            }
        }
        return Verdict.DENY;
    }

    /**
     * Maps trust.yml action keys ({@code build}, {@code break}, {@code interact}, {@code container-access}) to
     * capabilities. Unknown keys are ignored, so a typo cannot widen anything.
     */
    static EnumSet<Capability> trustActions(List<String> keys) {
        EnumSet<Capability> actions = EnumSet.noneOf(Capability.class);
        if (keys == null) {
            return actions;
        }
        for (String key : keys) {
            for (Capability capability : Capability.values()) {
                if (capability.configKey().equalsIgnoreCase(key == null ? "" : key.trim())) {
                    actions.add(capability);
                }
            }
        }
        return actions;
    }

    /**
     * An ender chest is personal storage, not a clan container, so right-clicking one inside a foreign claim is
     * allowed when {@code protection.yml} sets {@code ender-chest-in-foreign-claims}. Only opening it is exempt:
     * breaking, placing and entity actions keep the normal rules.
     */
    static boolean enderChestOpenAllowed(boolean switchOn, Action action, boolean enderChest) {
        return switchOn && enderChest && action == Action.INTERACT_BLOCKS;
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

    /**
     * Items that place a non-block entity when used on a block: armor stands, end crystals, boats, rafts and
     * minecarts. Matched by material name so every supported server version resolves the same set.
     */
    static boolean placesEntity(String materialName) {
        if (materialName == null) {
            return false;
        }
        return "ARMOR_STAND".equals(materialName) || "END_CRYSTAL".equals(materialName)
                || "BOAT".equals(materialName) || "MINECART".equals(materialName)
                || materialName.endsWith("_BOAT") || materialName.endsWith("_RAFT")
                || materialName.endsWith("_MINECART");
    }

    /** Blocks a player or mob can trample: farmland and turtle eggs. Matched by material name. */
    static boolean trampleTarget(String materialName) {
        return "FARMLAND".equals(materialName) || "TURTLE_EGG".equals(materialName);
    }

    /**
     * Mobs that take, break or replace blocks on their own (enderman, wither, ender dragon, ravager). Other mobs,
     * such as sheep eating grass, are left alone. Matched by entity type name.
     */
    static boolean blockChangingMob(String entityTypeName) {
        return "ENDERMAN".equals(entityTypeName) || "WITHER".equals(entityTypeName)
                || "ENDER_DRAGON".equals(entityTypeName) || "RAVAGER".equals(entityTypeName);
    }
}
