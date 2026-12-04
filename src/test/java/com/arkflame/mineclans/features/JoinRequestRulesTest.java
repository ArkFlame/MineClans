package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.JoinRequestRules.Decision;
import org.junit.Test;

public class JoinRequestRulesTest {

    private static Decision decide(boolean inClan, boolean open, boolean banned, boolean pending, int count, int max) {
        return JoinRequestRules.decideRequest(inClan, open, banned, pending, count, max);
    }

    @Test
    public void aPlayerAlreadyInAClanCannotRequestAnother() {
        assertEquals(Decision.ALREADY_IN_CLAN, decide(true, false, false, false, 0, 20));
    }

    @Test
    public void anOpenClanIsJoinedDirectlyNotRequested() {
        assertEquals(Decision.CLAN_OPEN, decide(false, true, false, false, 0, 20));
    }

    @Test
    public void aBannedPlayerIsRefusedBeforeAnythingIsQueued() {
        assertEquals(Decision.BANNED, decide(false, false, true, false, 0, 20));
    }

    @Test
    public void aSecondRequestFromTheSamePlayerIsNotQueuedTwice() {
        assertEquals(Decision.ALREADY_PENDING, decide(false, false, false, true, 1, 20));
    }

    @Test
    public void aClanAtItsPendingCapRefusesNewRequests() {
        assertEquals(Decision.FULL, decide(false, false, false, false, 20, 20));
        assertEquals(Decision.FULL, decide(false, false, false, false, 25, 20));
    }

    @Test
    public void justBelowTheCapTheRequestIsAllowed() {
        assertEquals(Decision.ALLOWED, decide(false, false, false, false, 19, 20));
        assertEquals(Decision.ALLOWED, decide(false, false, false, false, 0, 20));
    }

    @Test
    public void checksRunInTheDocumentedOrder() {
        // In a clan beats every other reason; open beats banned.
        assertEquals(Decision.ALREADY_IN_CLAN, decide(true, true, true, true, 99, 20));
        assertEquals(Decision.CLAN_OPEN, decide(false, true, true, true, 99, 20));
    }

    @Test
    public void onlyModeratorsAndAboveCanReviewRequests() {
        assertTrue(JoinRequestRules.canReview(Rank.MODERATOR));
        assertTrue(JoinRequestRules.canReview(Rank.COLEADER));
        assertTrue(JoinRequestRules.canReview(Rank.LEADER));
        assertFalse(JoinRequestRules.canReview(Rank.MEMBER));
        assertFalse(JoinRequestRules.canReview(Rank.RECRUIT));
        assertFalse(JoinRequestRules.canReview(null));
    }

    @Test
    public void accepting_or_denying_finds_the_request_by_name_ignoring_case() {
        java.util.Map<String, String> pending = new java.util.LinkedHashMap<>();
        pending.put("11111111-1111-1111-1111-111111111111", "Alex");
        pending.put("22222222-2222-2222-2222-222222222222", "Sam");
        assertEquals("22222222-2222-2222-2222-222222222222", JoinRequestFeature.pendingKey(pending, "sAM"));
        assertEquals(null, JoinRequestFeature.pendingKey(pending, "Nobody"));
    }

    @Test
    public void theCapNeverDropsBelowOne() {
        assertEquals(1, JoinRequestRules.clampCap(0));
        assertEquals(1, JoinRequestRules.clampCap(-5));
        assertEquals(20, JoinRequestRules.clampCap(20));
    }
}
