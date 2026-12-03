package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.api.results.ClaimResult;

/** Branch and boundary coverage for {@link ClaimRules#decideClaim}; every check runs in the documented order. */
public class ClaimRulesDecideClaimTest {
    private final UUID alpha = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private final UUID beta = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    /** Defaults describe a clean, successful overclaim; each test flips one input. */
    private ClaimResult decide(boolean claimerExists, UUID claimer, UUID owner, boolean ownerExists, int claimed,
            int limit, boolean adjacent, boolean raidable) {
        return ClaimRules.decideClaim(claimerExists, claimer, owner, ownerExists, claimed, limit, adjacent, raidable);
    }

    private ClaimResult overclaimBase(boolean adjacent, boolean raidable) {
        return decide(true, alpha, beta, true, 3, 40, adjacent, raidable);
    }

    @Test
    public void missingClaimingFactionIsNotFoundBeforeAnythingElse() {
        assertEquals(ClaimResult.FACTION_NOT_FOUND, decide(false, alpha, null, false, 0, 40, false, false));
        // Even when the chunk is already theirs, a missing faction is reported first.
        assertEquals(ClaimResult.FACTION_NOT_FOUND, decide(false, alpha, alpha, true, 0, 40, false, false));
    }

    @Test
    public void nullClaimerIsTreatedAsNotFound() {
        assertEquals(ClaimResult.FACTION_NOT_FOUND, decide(true, null, beta, true, 0, 40, true, true));
    }

    @Test
    public void ownChunkIsAlreadyClaimedEvenAtTheLimit() {
        assertEquals(ClaimResult.ALREADY_CLAIMED, decide(true, alpha, alpha, true, 40, 40, false, false));
        assertEquals(ClaimResult.ALREADY_CLAIMED, decide(true, alpha, alpha, true, 1, 40, false, false));
    }

    @Test
    public void limitBoundaryIsExclusive() {
        // One chunk under the limit still claims; holding exactly the limit is refused.
        assertEquals(ClaimResult.SUCCESS, decide(true, alpha, null, false, 39, 40, false, false));
        assertEquals(ClaimResult.CLAIM_LIMIT_REACHED, decide(true, alpha, null, false, 40, 40, false, false));
        assertEquals(ClaimResult.CLAIM_LIMIT_REACHED, decide(true, alpha, null, false, 41, 40, false, false));
    }

    @Test
    public void zeroLimitRefusesEverything() {
        assertEquals(ClaimResult.CLAIM_LIMIT_REACHED, decide(true, alpha, null, false, 0, 0, false, false));
    }

    @Test
    public void limitIsCheckedBeforeOverclaimRules() {
        assertEquals(ClaimResult.CLAIM_LIMIT_REACHED, decide(true, alpha, beta, true, 5, 5, false, false));
    }

    @Test
    public void unclaimedChunkSucceedsWithoutAdjacency() {
        assertEquals(ClaimResult.SUCCESS, decide(true, alpha, null, false, 0, 40, false, false));
    }

    @Test
    public void orphanedChunkOwnerIsReportedAsGoneBeforeAdjacency() {
        assertEquals(ClaimResult.CHUNK_FACTION_GONE, decide(true, alpha, beta, false, 0, 40, false, false));
        assertEquals(ClaimResult.CHUNK_FACTION_GONE, decide(true, alpha, beta, false, 0, 40, true, false));
        assertEquals(true, ClaimResult.CHUNK_FACTION_GONE.isSuccess());
    }

    @Test
    public void overclaimNeedsAnAdjacentChunk() {
        assertEquals(ClaimResult.NO_ADJACENT_CLAIM, overclaimBase(false, true));
    }

    @Test
    public void adjacentButNotRaidableIsRefused() {
        assertEquals(ClaimResult.NOT_RAIDABLE, overclaimBase(true, false));
    }

    @Test
    public void adjacentRaidableOverclaimSucceeds() {
        assertEquals(ClaimResult.SUCCESS, overclaimBase(true, true));
    }

    @Test
    public void adjacencyIsCheckedBeforeRaidability() {
        assertEquals(ClaimResult.NO_ADJACENT_CLAIM, overclaimBase(false, false));
    }
}
