package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/** Characterization of the rules pulled out of the unclaim and tpclaim subcommands. */
public class ClaimCommandRulesTest {
    private final FactionManager factions = new FactionManager(null);

    // ---- /f unclaim ----

    @Test
    public void adminForceUnclaimOnlyWhenNotAllAndAdmin() {
        assertTrue(FactionsUnclaimCommand.isAdminForceUnclaim(false, true));
        assertFalse(FactionsUnclaimCommand.isAdminForceUnclaim(true, true));
        assertFalse(FactionsUnclaimCommand.isAdminForceUnclaim(false, false));
    }

    @Test
    public void unclaimNeedsCoLeaderOrHigher() {
        assertFalse(FactionsUnclaimCommand.isCoLeaderOrHigher(Rank.RECRUIT));
        assertFalse(FactionsUnclaimCommand.isCoLeaderOrHigher(Rank.MODERATOR));
        assertFalse(FactionsUnclaimCommand.isCoLeaderOrHigher(Rank.MEMBER));
        assertTrue(FactionsUnclaimCommand.isCoLeaderOrHigher(Rank.COLEADER));
        assertTrue(FactionsUnclaimCommand.isCoLeaderOrHigher(Rank.LEADER));
    }

    @Test
    public void unknownOwnerIsReportedAsUnknown() {
        assertEquals("Clan desconocido", FactionsUnclaimCommand.claimOwnerName(null, "Clan desconocido"));
        Faction owner = factions.createFaction(UUID.randomUUID(), "Keepers");
        assertEquals(owner.getName(), FactionsUnclaimCommand.claimOwnerName(owner, "Clan desconocido"));
    }

    @Test
    public void claimOwnedByAnotherClanIsRefused() {
        UUID mine = UUID.randomUUID();
        ChunkCoordinate theirs = new ChunkCoordinate(UUID.randomUUID(), 1, 2, "world", "s", new Date());
        ChunkCoordinate own = new ChunkCoordinate(mine, 1, 2, "world", "s", new Date());
        assertTrue(FactionsUnclaimCommand.claimedByAnotherClan(theirs, mine));
        assertFalse(FactionsUnclaimCommand.claimedByAnotherClan(own, mine));
        assertFalse(FactionsUnclaimCommand.claimedByAnotherClan(null, mine));
    }

    // ---- /f tpclaim ----

    @Test
    public void claimIndexMustBeInsideTheListedClaims() {
        assertFalse(FactionsTPClaimCommand.isValidClaimIndex(-1, 3));
        assertTrue(FactionsTPClaimCommand.isValidClaimIndex(0, 3));
        assertTrue(FactionsTPClaimCommand.isValidClaimIndex(2, 3));
        assertFalse(FactionsTPClaimCommand.isValidClaimIndex(3, 3));
    }

    @Test
    public void claimOnAnotherServerIsRefused() {
        assertTrue(FactionsTPClaimCommand.isOnThisServer("alpha", "alpha"));
        assertFalse(FactionsTPClaimCommand.isOnThisServer("beta", "alpha"));
    }

    @Test
    public void teleportTargetIsChunkCentreAboveHighestBlock() {
        assertEquals(0 * 16 + 8, FactionsTPClaimCommand.blockCentre(0));
        assertEquals(-1 * 16 + 8, FactionsTPClaimCommand.blockCentre(-1));
        assertEquals(10 * 16 + 8, FactionsTPClaimCommand.blockCentre(10));
        assertEquals(64 + 1, FactionsTPClaimCommand.safeSpawnY(64));
    }
}
