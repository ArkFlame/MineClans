package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.listeners.ProtectionRules.Action;
import com.arkflame.mineclans.listeners.ProtectionRules.MobKind;
import com.arkflame.mineclans.listeners.ProtectionRules.Relation;

/** Every relation x action cell of the player policy, plus the non-player edge cases. No server needed. */
public class ProtectionRulesTest {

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
}
