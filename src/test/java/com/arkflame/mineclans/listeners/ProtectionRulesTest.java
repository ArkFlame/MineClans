package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.listeners.ProtectionRules.Action;
import com.arkflame.mineclans.listeners.ProtectionRules.Capability;
import com.arkflame.mineclans.listeners.ProtectionRules.Grants;
import com.arkflame.mineclans.listeners.ProtectionRules.MobKind;
import com.arkflame.mineclans.listeners.ProtectionRules.Relation;
import com.arkflame.mineclans.listeners.ProtectionRules.Verdict;

/** Every relation x action cell of the player policy, plus the non-player edge cases. No server needed. */
public class ProtectionRulesTest {

    @Test
    public void dispenserShotsAtUnclaimedBlocksAreAlwaysAllowed() {
        UUID clan = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
        assertTrue(ProtectionRules.dispenserMayFire(null, null));
        assertTrue(ProtectionRules.dispenserMayFire(clan, null));
    }

    @Test
    public void dispenserShotsAtClaimedBlocksAreAllowedOnlyFromTheSameOwner() {
        UUID owner = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
        UUID other = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
        assertTrue(ProtectionRules.dispenserMayFire(owner, owner));
        assertFalse(ProtectionRules.dispenserMayFire(other, owner));
        assertFalse(ProtectionRules.dispenserMayFire(null, owner));
    }

    @Test
    public void dispenserProjectileFollowsTheDispensersSwitch() {
        UUID owner = UUID.fromString("00000000-0000-0000-0000-0000000000c4");
        UUID other = UUID.fromString("00000000-0000-0000-0000-0000000000c5");
        // Switch off: every dispenser projectile is allowed, even into a foreign claim.
        assertTrue(ProtectionRules.dispenserProjectileMayFire(false, other, owner));
        assertTrue(ProtectionRules.dispenserProjectileMayFire(false, null, owner));
        // Switch on: the owner-match rule applies.
        assertTrue(ProtectionRules.dispenserProjectileMayFire(true, owner, owner));
        assertFalse(ProtectionRules.dispenserProjectileMayFire(true, other, owner));
        assertFalse(ProtectionRules.dispenserProjectileMayFire(true, null, owner));
        assertTrue(ProtectionRules.dispenserProjectileMayFire(true, other, null));
    }

    private static final UUID CLAN_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID CLAN_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Test
    public void relationOfResolvesOwnWildernessAndOtherClans() {
        assertEquals(Relation.WILDERNESS, ProtectionRules.relationOf(null, CLAN_A, Relation.ENEMY));
        assertEquals(Relation.WILDERNESS, ProtectionRules.relationOf(null, null, null));
        assertEquals(Relation.OWN, ProtectionRules.relationOf(CLAN_A, CLAN_A, Relation.ENEMY));
        assertEquals(Relation.ENEMY, ProtectionRules.relationOf(CLAN_B, CLAN_A, Relation.ENEMY));
        assertEquals(Relation.ALLY, ProtectionRules.relationOf(CLAN_B, CLAN_A, Relation.ALLY));
        assertEquals(Relation.TRUCE, ProtectionRules.relationOf(CLAN_B, CLAN_A, Relation.TRUCE));
        // A clanless actor (null faction) is never OWN; the cell owner is some other clan
        assertEquals(Relation.NEUTRAL, ProtectionRules.relationOf(CLAN_B, null, null));
    }

    @Test
    public void clanlessPlayerStandsAsNeutral() {
        assertEquals(Relation.NEUTRAL, ProtectionRules.relationOf(CLAN_A, null, null));
    }

    /** The full player matrix: only OWN and WILDERNESS may act, for every action. */
    @Test
    public void playerMatrixAllowsOwnAndWildernessOnly() {
        for (Action action : Action.values()) {
            for (Relation relation : Relation.values()) {
                boolean expected = relation == Relation.OWN || relation == Relation.WILDERNESS;
                assertEquals("relation " + relation + " action " + action, expected,
                        ProtectionRules.playerMayAct(relation, false));
            }
        }
    }

    @Test
    public void operatorBypassesEveryCell() {
        for (Action action : Action.values()) {
            for (Relation relation : Relation.values()) {
                assertTrue("op on " + relation + " for " + action, ProtectionRules.playerMayAct(relation, true));
            }
        }
    }

    @Test
    public void everyDenialNamesItsActionMessage() {
        assertEquals("factions.action.break_blocks", ProtectionRules.reasonKey(Action.BREAK_BLOCKS));
        assertEquals("factions.action.place_blocks", ProtectionRules.reasonKey(Action.PLACE_BLOCKS));
        assertEquals("factions.action.use_buckets", ProtectionRules.reasonKey(Action.USE_BUCKETS));
        assertEquals("factions.action.interact_blocks", ProtectionRules.reasonKey(Action.INTERACT_BLOCKS));
        assertEquals("factions.action.interact_entities", ProtectionRules.reasonKey(Action.INTERACT_ENTITIES));
        assertEquals("factions.action.damage_entities", ProtectionRules.reasonKey(Action.DAMAGE_ENTITIES));
        assertEquals("factions.action.enter_claims", ProtectionRules.reasonKey(Action.ENTER_CLAIMS));
    }

    @Test
    public void guardedEntitiesFollowTheirFlags() {
        assertTrue(ProtectionRules.entityGuarded(MobKind.ANIMAL, true, false));
        assertFalse(ProtectionRules.entityGuarded(MobKind.ANIMAL, false, true));
        assertTrue(ProtectionRules.entityGuarded(MobKind.ARMOR_STAND, false, true));
        assertFalse(ProtectionRules.entityGuarded(MobKind.ARMOR_STAND, true, false));
        assertFalse(ProtectionRules.entityGuarded(MobKind.OTHER_LIVING, true, true));
        // Item frames and minecarts are not LivingEntity: always checked
        assertTrue(ProtectionRules.entityGuarded(MobKind.NON_LIVING, false, false));
    }

    @Test
    public void explosionSparesOnlyClaimedCells() {
        assertTrue(ProtectionRules.explosionSpares(true, CLAN_A));
        assertFalse(ProtectionRules.explosionSpares(true, null));
        assertFalse(ProtectionRules.explosionSpares(false, CLAN_A));
    }

    @Test
    public void claimedCellProtectedRequiresFlagAndOwner() {
        assertTrue(ProtectionRules.claimedCellProtected(true, CLAN_A));
        assertFalse(ProtectionRules.claimedCellProtected(true, null));
        assertFalse(ProtectionRules.claimedCellProtected(false, CLAN_A));
    }

    /** Piston pushing a block from its own claim across into another clan's claim is refused. */
    @Test
    public void pistonPushingAcrossIntoAnotherClanIsBlocked() {
        assertTrue(ProtectionRules.pistonBlocked(true, CLAN_A, CLAN_A,
                Collections.singletonList(CLAN_A), Collections.singletonList(CLAN_B)));
    }

    /** A piston in another clan's claim whose head pushes into our cell is refused by the head check. */
    @Test
    public void pistonHeadCellInForeignClaimIsBlocked() {
        assertTrue(ProtectionRules.pistonBlocked(true, CLAN_A, CLAN_B, Collections.<UUID>emptyList(),
                Collections.<UUID>emptyList()));
    }

    /** A block pushed out of a claim into wilderness is allowed: the destination is unowned. */
    @Test
    public void pistonPushingOutIntoWildernessIsAllowed() {
        assertFalse(ProtectionRules.pistonBlocked(true, CLAN_A, CLAN_A,
                Collections.singletonList(CLAN_A), Collections.singletonList((UUID) null)));
    }

    /** A wilderness piston pulling a block out of a claim is refused: the moved block is owned. */
    @Test
    public void wildernessPistonMovingClaimedBlockIsBlocked() {
        assertTrue(ProtectionRules.pistonBlocked(true, null, null,
                Collections.singletonList(CLAN_A), Collections.singletonList((UUID) null)));
    }

    @Test
    public void pistonWithFlagOffIsAlwaysAllowed() {
        assertFalse(ProtectionRules.pistonBlocked(false, CLAN_A, CLAN_B,
                Arrays.asList(CLAN_B), Arrays.asList(CLAN_B)));
    }

    @Test
    public void pistonInsideOneClaimIsAllowed() {
        assertFalse(ProtectionRules.pistonBlocked(true, CLAN_A, CLAN_A,
                Arrays.asList(CLAN_A, null), Arrays.asList(CLAN_A, CLAN_A)));
    }

    /** Fluid from a claim into wilderness is fine; into a claim from wilderness or another clan is refused. */
    @Test
    public void fluidFlowIntoAClaimIsBlockedUnlessSameOwner() {
        assertFalse(ProtectionRules.fluidBlocked(true, CLAN_A, null));
        assertFalse(ProtectionRules.fluidBlocked(true, CLAN_A, CLAN_A));
        assertFalse(ProtectionRules.fluidBlocked(true, null, null));
        assertTrue(ProtectionRules.fluidBlocked(true, null, CLAN_A));
        assertTrue(ProtectionRules.fluidBlocked(true, CLAN_B, CLAN_A));
        assertFalse(ProtectionRules.fluidBlocked(false, CLAN_B, CLAN_A));
    }

    @Test
    public void hopperAndDispenserTransfersNeedTheSameOwner() {
        assertFalse(ProtectionRules.transferBlocked(true, null, null));
        assertFalse(ProtectionRules.transferBlocked(true, CLAN_A, CLAN_A));
        assertTrue(ProtectionRules.transferBlocked(true, CLAN_A, null));
        assertTrue(ProtectionRules.transferBlocked(true, null, CLAN_A));
        assertTrue(ProtectionRules.transferBlocked(true, CLAN_A, CLAN_B));
        assertFalse(ProtectionRules.transferBlocked(false, CLAN_A, CLAN_B));
    }

    /** The relation x action cells the listener actually reaches, with a clanless and an enemy actor. */
    @Test
    public void enemyInClaimIsDeniedForEveryAction() {
        Relation enemy = ProtectionRules.relationOf(CLAN_A, CLAN_B, Relation.ENEMY);
        for (Action action : Action.values()) {
            assertFalse(action.name(), ProtectionRules.playerMayAct(enemy, false));
        }
    }

    @Test
    public void wildernessListsStayUnprotectedForNonPlayerRules() {
        List<UUID> none = Collections.singletonList((UUID) null);
        assertFalse(ProtectionRules.pistonBlocked(true, null, null, none, none));
        assertFalse(ProtectionRules.fluidBlocked(true, null, null));
        assertFalse(ProtectionRules.claimedCellProtected(true, null));
    }

    @Test
    public void everyActionMapsToAGrantableCapabilityOrNone() {
        assertEquals(Capability.BREAK, ProtectionRules.capabilityOf(Action.BREAK_BLOCKS, false));
        assertEquals(Capability.BUILD, ProtectionRules.capabilityOf(Action.PLACE_BLOCKS, false));
        assertEquals(Capability.BUILD, ProtectionRules.capabilityOf(Action.USE_BUCKETS, false));
        assertEquals(Capability.INTERACT, ProtectionRules.capabilityOf(Action.INTERACT_BLOCKS, false));
        assertEquals(Capability.CONTAINER, ProtectionRules.capabilityOf(Action.INTERACT_BLOCKS, true));
        assertEquals(Capability.INTERACT, ProtectionRules.capabilityOf(Action.INTERACT_ENTITIES, false));
        // Damage and claim entry are never grantable, whatever the config says
        assertNull(ProtectionRules.capabilityOf(Action.DAMAGE_ENTITIES, false));
        assertNull(ProtectionRules.capabilityOf(Action.ENTER_CLAIMS, false));
    }

    @Test
    public void grantsDefaultToNothingAndNeverCoverNonGrantableRelations() {
        for (Relation relation : Relation.values()) {
            for (Capability capability : Capability.values()) {
                assertFalse(relation + " " + capability, Grants.NONE.allows(relation, capability));
            }
        }
        // Explicit false is the same as absent
        Grants offExplicitly = Grants.builder().grant(Relation.ALLY, Capability.BUILD, false).build();
        assertFalse(offExplicitly.allows(Relation.ALLY, Capability.BUILD));
    }

    @Test
    public void builderRefusesRelationsThatCannotHoldGrants() {
        Grants.Builder builder = Grants.builder();
        for (Relation relation : new Relation[] {Relation.OWN, Relation.WILDERNESS, Relation.NEUTRAL,
                Relation.ENEMY}) {
            try {
                builder.grant(relation, Capability.BUILD, true);
                fail("grant accepted for " + relation);
            } catch (IllegalArgumentException expected) {
                // Enemies and neutral clans must never widen through a config typo
            }
        }
    }

    @Test
    public void grantsAreIndependentPerRelationAndCapability() {
        Grants grants = Grants.builder()
                .grant(Relation.ALLY, Capability.BUILD, true)
                .grant(Relation.TRUCE, Capability.CONTAINER, true)
                .build();
        for (Capability capability : Capability.values()) {
            assertEquals("ally " + capability, capability == Capability.BUILD,
                    grants.allows(Relation.ALLY, capability));
            assertEquals("truce " + capability, capability == Capability.CONTAINER,
                    grants.allows(Relation.TRUCE, capability));
        }
        assertFalse(grants.allows(Relation.ENEMY, Capability.BUILD));
        assertFalse(grants.allows(Relation.NEUTRAL, Capability.CONTAINER));
    }

    /** Every ally and truce cell of the action matrix: a granted capability opens exactly its own actions. */
    @Test
    public void grantedCapabilityOpensOnlyItsOwnActions() {
        for (Relation relation : new Relation[] {Relation.ALLY, Relation.TRUCE}) {
            for (Capability granted : Capability.values()) {
                Grants grants = Grants.builder().grant(relation, granted, true).build();
                for (Action action : Action.values()) {
                    for (boolean container : new boolean[] {false, true}) {
                        Capability needed = ProtectionRules.capabilityOf(action, container);
                        assertEquals(relation + " granted " + granted + " action " + action + " container "
                                + container, needed == granted,
                                ProtectionRules.playerMayAct(relation, false, needed, grants));
                    }
                }
            }
        }
    }

    @Test
    public void containerCellNeedsTheContainerGrantNotTheInteractGrant() {
        Grants interactOnly = Grants.builder().grant(Relation.ALLY, Capability.INTERACT, true).build();
        assertTrue(ProtectionRules.playerMayAct(Relation.ALLY, false, Capability.INTERACT, interactOnly));
        assertFalse(ProtectionRules.playerMayAct(Relation.ALLY, false, Capability.CONTAINER, interactOnly));
        Grants containerOnly = Grants.builder().grant(Relation.ALLY, Capability.CONTAINER, true).build();
        assertTrue(ProtectionRules.playerMayAct(Relation.ALLY, false, Capability.CONTAINER, containerOnly));
        assertFalse(ProtectionRules.playerMayAct(Relation.ALLY, false, Capability.INTERACT, containerOnly));
    }

    @Test
    public void grantsNeverReachEnemiesNeutralsOrClanlessEvenWhenAllOn() {
        Grants everything = Grants.builder()
                .grant(Relation.ALLY, Capability.BUILD, true).grant(Relation.ALLY, Capability.BREAK, true)
                .grant(Relation.ALLY, Capability.INTERACT, true).grant(Relation.ALLY, Capability.CONTAINER, true)
                .grant(Relation.TRUCE, Capability.BUILD, true).grant(Relation.TRUCE, Capability.BREAK, true)
                .grant(Relation.TRUCE, Capability.INTERACT, true).grant(Relation.TRUCE, Capability.CONTAINER, true)
                .build();
        for (Action action : Action.values()) {
            for (Capability capability : new Capability[] {ProtectionRules.capabilityOf(action, false),
                    ProtectionRules.capabilityOf(action, true)}) {
                assertFalse(action + " enemy", ProtectionRules.playerMayAct(Relation.ENEMY, false, capability,
                        everything));
                assertFalse(action + " neutral", ProtectionRules.playerMayAct(Relation.NEUTRAL, false, capability,
                        everything));
            }
            assertFalse(action + " null grants", ProtectionRules.playerMayAct(Relation.ALLY, false,
                    ProtectionRules.capabilityOf(action, false), null));
        }
        // Operators still bypass everything; a null capability is never granted, even to an ally
        assertTrue(ProtectionRules.playerMayAct(Relation.ENEMY, true, null, Grants.NONE));
        assertFalse(ProtectionRules.playerMayAct(Relation.ALLY, false, null, everything));
    }

    @Test
    public void configPathsNameEachRelationAndCapability() {
        assertEquals("ally.build", ProtectionRules.configPath(Relation.ALLY, Capability.BUILD));
        assertEquals("ally.break", ProtectionRules.configPath(Relation.ALLY, Capability.BREAK));
        assertEquals("ally.interact", ProtectionRules.configPath(Relation.ALLY, Capability.INTERACT));
        assertEquals("ally.container-access", ProtectionRules.configPath(Relation.ALLY, Capability.CONTAINER));
        assertEquals("truce.build", ProtectionRules.configPath(Relation.TRUCE, Capability.BUILD));
        assertEquals("truce.container-access", ProtectionRules.configPath(Relation.TRUCE, Capability.CONTAINER));
    }

    @Test
    public void unloadedMembershipDeniesOtherClansInsteadOfGuessing() {
        Grants all = Grants.builder().grant(Relation.ALLY, Capability.BUILD, true).build();
        assertEquals(Verdict.DENY_LOADING,
                ProtectionRules.playerVerdict(CLAN_A, null, Relation.NEUTRAL, false, false, Capability.BUILD, all));
        // Even the owner of the claim is held until its membership is cached: no guessing either way
        assertEquals(Verdict.DENY_LOADING,
                ProtectionRules.playerVerdict(CLAN_A, CLAN_A, Relation.NEUTRAL, false, false, Capability.BUILD, all));
        // An ally with a grant is still held while the lookup is cold
        assertEquals(Verdict.DENY_LOADING,
                ProtectionRules.playerVerdict(CLAN_B, CLAN_A, Relation.ALLY, false, false, Capability.BUILD, all));
        // Wilderness and operators never wait for the lookup
        assertEquals(Verdict.ALLOW,
                ProtectionRules.playerVerdict(null, null, Relation.NEUTRAL, false, false, Capability.BUILD, all));
        assertEquals(Verdict.ALLOW,
                ProtectionRules.playerVerdict(CLAN_A, null, Relation.NEUTRAL, false, true, Capability.BUILD, all));
    }

    @Test
    public void cachedMembershipDecidesEveryRelationThroughTheVerdict() {
        Grants allyBuild = Grants.builder().grant(Relation.ALLY, Capability.BUILD, true).build();
        assertEquals(Verdict.ALLOW, ProtectionRules.playerVerdict(CLAN_A, CLAN_A, Relation.NEUTRAL, true, false,
                Capability.BREAK, Grants.NONE));
        assertEquals(Verdict.ALLOW, ProtectionRules.playerVerdict(CLAN_B, CLAN_A, Relation.ALLY, true, false,
                Capability.BUILD, allyBuild));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(CLAN_B, CLAN_A, Relation.ALLY, true, false,
                Capability.BREAK, allyBuild));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(CLAN_B, CLAN_A, Relation.NEUTRAL, true, false,
                Capability.BUILD, allyBuild));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(CLAN_B, null, Relation.NEUTRAL, true, false,
                Capability.BUILD, allyBuild));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(CLAN_B, CLAN_A, Relation.ENEMY, true, false,
                null, allyBuild));
    }

    /** The relation the listener reads from the actor's clan decides whether a grant can apply at all. */
    @Test
    public void clanRelationTypesMapToTheProtectionStanding() {
        assertEquals(Relation.ALLY, ProtectionRules.standingOf(RelationType.ALLY));
        assertEquals(Relation.TRUCE, ProtectionRules.standingOf(RelationType.TRUCE));
        assertEquals(Relation.ENEMY, ProtectionRules.standingOf(RelationType.ENEMY));
        assertEquals(Relation.NEUTRAL, ProtectionRules.standingOf(RelationType.NEUTRAL));
        assertEquals(Relation.NEUTRAL, ProtectionRules.standingOf(RelationType.SAME_FACTION));
        assertEquals(Relation.NEUTRAL, ProtectionRules.standingOf(null));
    }

    /** An ender chest is personal storage: opening it in a foreign claim passes only with the switch on. */
    @Test
    public void enderChestOpenIsExemptOnlyWithTheSwitchAndOnlyForInteract() {
        assertTrue(ProtectionRules.enderChestOpenAllowed(true, Action.INTERACT_BLOCKS, true));
        assertFalse(ProtectionRules.enderChestOpenAllowed(false, Action.INTERACT_BLOCKS, true));
        // Not an ender chest: the clan container rule still applies to chests and barrels
        assertFalse(ProtectionRules.enderChestOpenAllowed(true, Action.INTERACT_BLOCKS, false));
        // Placing or breaking an ender chest stays under the normal claim rules
        assertFalse(ProtectionRules.enderChestOpenAllowed(true, Action.BREAK_BLOCKS, true));
        assertFalse(ProtectionRules.enderChestOpenAllowed(true, Action.PLACE_BLOCKS, true));
        assertFalse(ProtectionRules.enderChestOpenAllowed(true, Action.INTERACT_ENTITIES, true));
    }

    @Test
    public void boardingVehiclesUsesTheInteractGrantAndIsNeverOpenToStrangers() {
        assertEquals(Capability.INTERACT, ProtectionRules.capabilityOf(Action.USE_VEHICLES, false));
        Grants allyInteract = Grants.builder().grant(Relation.ALLY, Capability.INTERACT, true).build();
        assertTrue(ProtectionRules.playerMayAct(Relation.ALLY, false, Capability.INTERACT, allyInteract));
        assertFalse(ProtectionRules.playerMayAct(Relation.NEUTRAL, false, Capability.INTERACT, allyInteract));
        assertFalse(ProtectionRules.playerMayAct(Relation.ENEMY, false, Capability.INTERACT, allyInteract));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(UUID.randomUUID(), UUID.randomUUID(),
                Relation.ENEMY, true, false, Capability.INTERACT, Grants.NONE));
    }

    @Test
    public void placedEntityItemsAreMatchedByNameAcrossVersions() {
        for (String name : Arrays.asList("ARMOR_STAND", "END_CRYSTAL", "OAK_BOAT", "BOAT", "SPRUCE_CHEST_BOAT",
                "BAMBOO_RAFT", "MINECART", "CHEST_MINECART", "TNT_MINECART")) {
            assertTrue(name, ProtectionRules.placesEntity(name));
        }
        for (String name : Arrays.asList("STONE", "ITEM_FRAME", "PAINTING", "BOW", "BOAT_SPAWN_EGG", null)) {
            assertFalse(String.valueOf(name), ProtectionRules.placesEntity(name));
        }
    }

    @Test
    public void trampleTargetsAreFarmlandAndTurtleEggsOnly() {
        assertTrue(ProtectionRules.trampleTarget("FARMLAND"));
        assertTrue(ProtectionRules.trampleTarget("TURTLE_EGG"));
        assertFalse(ProtectionRules.trampleTarget("GRASS_BLOCK"));
        assertFalse(ProtectionRules.trampleTarget(null));
    }

    @Test
    public void onlyBlockTakingMobsAreGuarded() {
        for (String name : Arrays.asList("ENDERMAN", "WITHER", "ENDER_DRAGON", "RAVAGER")) {
            assertTrue(name, ProtectionRules.blockChangingMob(name));
        }
        // Sheep eating grass and other harmless block changes are not guarded
        assertFalse(ProtectionRules.blockChangingMob("SHEEP"));
        assertFalse(ProtectionRules.blockChangingMob("FALLING_BLOCK"));
    }
}
