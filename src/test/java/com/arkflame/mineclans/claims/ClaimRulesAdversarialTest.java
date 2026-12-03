package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class ClaimRulesAdversarialTest {

    @Test
    public void nonFinitePowerNeverOverclaimsUnderEitherRule() {
        assertFalse(ClaimRules.canOverclaim(Double.NaN, 0, false));
        assertFalse(ClaimRules.canOverclaim(Double.NaN, 50, true));
        assertFalse(ClaimRules.canOverclaim(Double.POSITIVE_INFINITY, 50, true));
        assertTrue(ClaimRules.canOverclaim(Double.NEGATIVE_INFINITY, 0, false));
    }

    @Test
    public void negativeClaimCountsAreTreatedAsZero() {
        assertFalse(ClaimRules.canOverclaim(0, -7, true));
        assertTrue(ClaimRules.canOverclaim(-0.5, -7, true));
        assertFalse(ClaimRules.canOverclaim(0, Integer.MIN_VALUE, true));
    }

    @Test
    public void overclaimBoundaryIsStrictAtPowerEqualToClaims() {
        assertFalse(ClaimRules.canOverclaim(10, 10, true));
        assertTrue(ClaimRules.canOverclaim(9.999, 10, true));
        assertFalse(ClaimRules.canOverclaim(0, 0, true));
    }

    @Test
    public void deathLossRejectsNanInfinityAndNegativeZero() {
        assertEquals(0, ClaimRules.sanitizedDeathLoss(Double.NaN), 0);
        assertEquals(0, ClaimRules.sanitizedDeathLoss(Double.POSITIVE_INFINITY), 0);
        assertEquals(0, ClaimRules.sanitizedDeathLoss(Double.NEGATIVE_INFINITY), 0);
        assertEquals(0, ClaimRules.sanitizedDeathLoss(-0.0), 0);
        assertEquals(0.25, ClaimRules.sanitizedDeathLoss(0.25), 0);
    }

    @Test
    public void unclaimedCellsAreNeverForeignOrSameOwnerAsAClan() {
        UUID clan = UUID.randomUUID();
        assertFalse(ClaimRules.isForeign(null, null));
        assertFalse(ClaimRules.isForeign(clan, null));
        assertFalse(ClaimRules.sameOwner(clan, null));
        assertTrue(ClaimRules.sameOwner(null, null));
    }
}
