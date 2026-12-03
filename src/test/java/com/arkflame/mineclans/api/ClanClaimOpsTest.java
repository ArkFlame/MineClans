package com.arkflame.mineclans.api;

import static org.junit.Assert.assertFalse;

import java.util.UUID;

import org.junit.Test;

/**
 * Characterizes the null guards of {@link ClanClaimOps} that run before any {@link ApiContext} lookup,
 * so the tests need no server, faction manager or claim store.
 */
public class ClanClaimOpsTest {
    /** Empty context: the null guards return before any manager is read, so no server state is needed. */
    private final ClanClaimOps ops = new ClanClaimOps(new ApiContext(null, null, null, null));

    @Test
    public void nullPlayerIsNeverOnTheSameTeam() {
        // Regression: isSameTeam dereferenced the player before checking the target id, so a null player
        // (for example an offline Bukkit lookup) threw a NullPointerException instead of answering false.
        assertFalse(ops.isSameTeam(null, UUID.randomUUID()));
    }

    @Test
    public void nullTargetFactionIsNeverOnTheSameTeam() {
        assertFalse(ops.isSameTeam(null, null));
    }

    @Test
    public void cachedSameTeamCheckAnswersFalseForMissingInputs() {
        assertFalse(ops.isSameTeamCached(null, UUID.randomUUID()));
        assertFalse(ops.isSameTeamCached(null, null));
    }

    @Test
    public void unclaimWithoutFactionIdDoesNothing() {
        assertFalse(ops.unclaimChunk(null, null, 0, 0, "world"));
    }
}
