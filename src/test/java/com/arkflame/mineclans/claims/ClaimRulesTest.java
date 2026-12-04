package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class ClaimRulesTest {
    private final UUID alpha = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private final UUID beta = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Test
    public void crossingIntoAnotherFactionIsForeign() {
        assertTrue(ClaimRules.isForeign(null, alpha));
        assertTrue(ClaimRules.isForeign(beta, alpha));
    }

    @Test
    public void ownOrUnclaimedCellsAreNotForeign() {
        assertFalse(ClaimRules.isForeign(alpha, alpha));
        assertFalse(ClaimRules.isForeign(alpha, null));
        assertFalse(ClaimRules.isForeign(null, null));
    }

    @Test
    public void itemTransfersNeedMatchingOwners() {
        assertTrue(ClaimRules.sameOwner(null, null));
        assertTrue(ClaimRules.sameOwner(alpha, alpha));
        assertFalse(ClaimRules.sameOwner(alpha, null));
        assertFalse(ClaimRules.sameOwner(null, beta));
        assertFalse(ClaimRules.sameOwner(alpha, beta));
    }

    @Test
    public void defaultOverclaimStaysNegativePowerOnly() {
        assertTrue(ClaimRules.canOverclaim(-0.5, 0, false));
        assertFalse(ClaimRules.canOverclaim(0, 50, false));
        assertFalse(ClaimRules.canOverclaim(3, 4, false));
    }

    @Test
    public void claimsRuleOverclaimsWhenPowerBelowClaimCount() {
        assertTrue(ClaimRules.canOverclaim(3, 4, true));
        assertFalse(ClaimRules.canOverclaim(4, 4, true));
        assertFalse(ClaimRules.canOverclaim(10, 4, true));
        assertTrue(ClaimRules.canOverclaim(-1, 0, true));
        assertFalse(ClaimRules.canOverclaim(0, 0, true));
    }

    @Test
    public void deathLossIgnoresNonPositiveOrNonFiniteValues() {
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(0D), 0D);
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(-2D), 0D);
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(Double.NaN), 0D);
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(Double.POSITIVE_INFINITY), 0D);
        assertEquals(1.5D, ClaimRules.sanitizedDeathLoss(1.5D), 0D);
    }

    @Test
    public void disabledPowerNeverMakesAClanRaidable() {
        assertFalse(ClaimRules.canOverclaim(-5, 0, false, false));
        assertFalse(ClaimRules.canOverclaim(0, 50, true, false));
        assertTrue(ClaimRules.canOverclaim(-5, 0, false, true));
    }

    @Test
    public void disabledPowerCostsNoDeathLoss() {
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(2D, false), 0D);
        assertEquals(2D, ClaimRules.sanitizedDeathLoss(2D, true), 0D);
    }
}
