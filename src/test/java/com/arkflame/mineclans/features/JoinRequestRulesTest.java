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
    public void anAcceptedRequestFromAPlayerWhoJoinedAnotherClanIsNotInvited() {
        // The request was made before the player joined another clan: accepting it must not invite them again.
        assertFalse(JoinRequestRules.inviteOnAccept(true, true));
        assertTrue(JoinRequestRules.inviteOnAccept(true, false));
    }

    @Test
    public void denyNeverInvitesTheRequester() {
        assertFalse(JoinRequestRules.inviteOnAccept(false, false));
        assertFalse(JoinRequestRules.inviteOnAccept(false, true));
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

    @Test
    public void aRecentDenyBlocksANewRequestBeforeTheCapIsChecked() {
        assertEquals(Decision.DENIED_RECENTLY, JoinRequestRules.decideRequest(false, false, false, false, 0, 20, true));
        assertEquals(Decision.ALREADY_PENDING, JoinRequestRules.decideRequest(false, false, false, true, 0, 20, true));
        assertEquals(Decision.ALLOWED, JoinRequestRules.decideRequest(false, false, false, false, 0, 20, false));
    }

    @Test
    public void aStoredRequestCarriesItsTimeAndName() {
        String stored = JoinRequestRules.encode(1_000L, "Sam");
        assertEquals("1000|Sam", stored);
        assertEquals(1_000L, JoinRequestRules.createdAt(stored));
        assertEquals("Sam", JoinRequestRules.name(stored));
    }

    @Test
    public void aLegacyValueWithoutATimeIsNamedAndNeverExpires() {
        assertEquals("Sam", JoinRequestRules.name("Sam"));
        assertEquals(0L, JoinRequestRules.createdAt("Sam"));
        assertFalse(JoinRequestRules.expired(0L, Long.MAX_VALUE / 2, 3_600_000L));
    }

    @Test
    public void aRequestExpiresOnceItIsOlderThanTheWindow() {
        long hour = 3_600_000L;
        assertFalse(JoinRequestRules.expired(1_000L, 1_000L + 72 * hour - 1, 72 * hour));
        assertTrue(JoinRequestRules.expired(1_000L, 1_000L + 72 * hour, 72 * hour));
    }

    @Test
    public void zeroExpiryHoursKeepsRequestsForever() {
        assertFalse(JoinRequestRules.expired(1_000L, Long.MAX_VALUE / 2, 0L));
    }

    @Test
    public void expiredKeysAreListedWithoutTouchingLiveOnes() {
        long hour = 3_600_000L;
        java.util.Map<String, String> pending = new java.util.LinkedHashMap<>();
        pending.put("old", JoinRequestRules.encode(0L + 1, "Old"));
        pending.put("new", JoinRequestRules.encode(100 * hour, "New"));
        pending.put("legacy", "Legacy");
        java.util.Set<String> expired = JoinRequestRules.expiredKeys(pending, 100 * hour + 1, 72 * hour);
        assertEquals(java.util.Collections.singleton("old"), expired);
    }

    @Test
    public void aDenyCooldownRunsForItsWholeWindowOnly() {
        long hour = 3_600_000L;
        assertTrue(JoinRequestRules.deniedRecently(10L, 10L + hour, 24 * hour));
        assertFalse(JoinRequestRules.deniedRecently(10L, 10L + 24 * hour, 24 * hour));
        assertFalse(JoinRequestRules.deniedRecently(0L, 5L, 24 * hour));
        assertFalse(JoinRequestRules.deniedRecently(10L, 11L, 0L));
    }

    @Test
    public void aClanAlertIsThrottledByItsCooldown() {
        assertTrue(JoinRequestRules.alertDue(0L, 5_000L, 60_000L));
        assertFalse(JoinRequestRules.alertDue(5_000L, 30_000L, 60_000L));
        assertTrue(JoinRequestRules.alertDue(5_000L, 65_000L, 60_000L));
        assertTrue(JoinRequestRules.alertDue(5_000L, 5_001L, 0L));
    }

    @Test
    public void anAlertReachesOnlyReviewersWhoHoldTheInvitePermission() {
        assertTrue(JoinRequestRules.alertsRecipient(Rank.MODERATOR, true));
        assertFalse(JoinRequestRules.alertsRecipient(Rank.RECRUIT, true));
        assertFalse(JoinRequestRules.alertsRecipient(Rank.MODERATOR, false));
        assertFalse(JoinRequestRules.alertsRecipient(null, true));
    }

    @Test
    public void completionOffersOnlyPrefixMatchesInNameOrder() {
        java.util.List<String> names = java.util.Arrays.asList("Zed", "alex", "Alpha", "Bo");
        assertEquals(java.util.Arrays.asList("alex", "Alpha"), JoinRequestRules.namesStartingWith(names, "AL"));
        assertEquals(java.util.Arrays.asList("alex", "Alpha", "Bo", "Zed"), JoinRequestRules.namesStartingWith(names, ""));
        assertTrue(JoinRequestRules.namesStartingWith(names, "q").isEmpty());
    }
}
