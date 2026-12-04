package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimAlertRules.Kind;

public class ClaimAlertRulesTest {

    private static final UUID CLAN = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final long NEVER = Long.MIN_VALUE;

    @Test
    public void aClanIsDroppableOnlyWhenEverySlotIsDueOrNeverSent() {
        long cooldown = 60_000L;
        long now = 100_000L;
        assertTrue("never-sent slots are due", ClaimAlertRules.allSlotsDue(new long[] {NEVER, NEVER}, NEVER, now, cooldown));
        assertTrue("both slots past the cooldown",
                ClaimAlertRules.allSlotsDue(new long[] {NEVER, 30_000L}, NEVER, now, cooldown));
        assertFalse("one raid slot still inside the cooldown keeps the clan",
                ClaimAlertRules.allSlotsDue(new long[] {90_000L, NEVER}, NEVER, now, cooldown));
        assertTrue("a last-sent time in the future counts as due, the same as due()",
                ClaimAlertRules.allSlotsDue(new long[] {now + 1L, NEVER}, NEVER, now, cooldown));
    }

    @Test
    public void cooldownConvertsSecondsAndClampsToTheCap() {
        assertEquals(60_000L, ClaimAlertRules.cooldownMillis(60));
        assertEquals(0L, ClaimAlertRules.cooldownMillis(0));
        assertEquals(0L, ClaimAlertRules.cooldownMillis(-5));
        assertEquals(3_600_000L, ClaimAlertRules.cooldownMillis(999_999));
    }

    @Test
    public void firstAlertAlwaysGoesOut() {
        assertTrue(ClaimAlertRules.shouldSend(null, 1_000L, 60_000L));
    }

    @Test
    public void alertIsHeldUntilTheCooldownPasses() {
        assertFalse(ClaimAlertRules.shouldSend(1_000L, 30_999L, 30_000L));
        assertTrue(ClaimAlertRules.shouldSend(1_000L, 31_000L, 30_000L));
        assertTrue(ClaimAlertRules.shouldSend(1_000L, 500_000L, 30_000L));
    }

    @Test
    public void zeroCooldownNeverHoldsAnAlert() {
        assertTrue(ClaimAlertRules.shouldSend(5_000L, 5_000L, 0L));
    }

    @Test
    public void clockMovingBackwardsDoesNotSilenceAlertsForever() {
        assertTrue(ClaimAlertRules.shouldSend(10_000L, 9_000L, 60_000L));
    }

    @Test
    public void sameTeamAndWildernessNeverCountAsIntrusion() {
        assertFalse(ClaimAlertRules.isIntrusion(true, CLAN));
        assertFalse(ClaimAlertRules.isIntrusion(false, null));
        assertTrue(ClaimAlertRules.isIntrusion(false, CLAN));
    }

    @Test
    public void moderatorsOnlyFiltersRecipients() {
        assertTrue(ClaimAlertRules.isRecipient(false, false));
        assertTrue(ClaimAlertRules.isRecipient(true, false));
        assertFalse(ClaimAlertRules.isRecipient(false, true));
        assertTrue(ClaimAlertRules.isRecipient(true, true));
    }

    @Test
    public void raidAndIntrusionCooldownsAreSeparateForTheSameClan() {
        assertNotEquals(ClaimAlertRules.cooldownKey(Kind.RAID, CLAN),
                ClaimAlertRules.cooldownKey(Kind.INTRUSION, CLAN));
        assertEquals(ClaimAlertRules.cooldownKey(Kind.RAID, CLAN),
                ClaimAlertRules.cooldownKey(Kind.RAID, CLAN));
    }

    /** The primitive path matches the boxed one: nothing sent yet is due, inside cooldown is not, after it is. */
    @Test
    public void primitiveDueMatchesBoxedShouldSend() {
        assertTrue(ClaimAlertRules.due(false, 0L, 1_000L, 60_000L));
        assertFalse(ClaimAlertRules.due(true, 1_000L, 30_000L, 60_000L));
        assertTrue(ClaimAlertRules.due(true, 1_000L, 61_000L, 60_000L));
        assertTrue(ClaimAlertRules.due(true, 50_000L, 10_000L, 60_000L));
        assertEquals(ClaimAlertRules.shouldSend(null, 5L, 60_000L), ClaimAlertRules.due(false, 0L, 5L, 60_000L));
        assertEquals(ClaimAlertRules.shouldSend(1_000L, 30_000L, 60_000L),
                ClaimAlertRules.due(true, 1_000L, 30_000L, 60_000L));
    }
}
