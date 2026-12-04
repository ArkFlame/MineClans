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
}
