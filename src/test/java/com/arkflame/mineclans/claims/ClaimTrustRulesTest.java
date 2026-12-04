package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;

public class ClaimTrustRulesTest {

    @Test
    public void plainOutsiderIsTrusted() {
        assertEquals(AddResult.ADDED, ClaimTrustRules.decideAdd(false, false, false, false, 0, 25));
    }

    @Test
    public void refusalsRunInOrder() {
        // Self beats everything else.
        assertEquals(AddResult.SELF, ClaimTrustRules.decideAdd(true, true, true, true, 99, 25));
        // Member beats enemy and already-trusted.
        assertEquals(AddResult.MEMBER, ClaimTrustRules.decideAdd(false, true, true, true, 99, 25));
        // Enemy beats already-trusted and the limit: an enemy can never be on the list.
        assertEquals(AddResult.ENEMY, ClaimTrustRules.decideAdd(false, false, true, true, 99, 25));
    }

    @Test
    public void alreadyTrustedIsReportedBeforeLimit() {
        assertEquals(AddResult.ALREADY_TRUSTED, ClaimTrustRules.decideAdd(false, false, false, true, 25, 25));
    }

    @Test
    public void limitRefusesTheNextPlayerExactlyAtCap() {
        assertEquals(AddResult.LIMIT_REACHED, ClaimTrustRules.decideAdd(false, false, false, false, 25, 25));
        assertEquals(AddResult.ADDED, ClaimTrustRules.decideAdd(false, false, false, false, 24, 25));
    }

    @Test
    public void configuredLimitIsClamped() {
        assertEquals(1, ClaimTrustRules.sanitizedMax(0));
        assertEquals(1, ClaimTrustRules.sanitizedMax(-7));
        assertEquals(ClaimTrustRules.MAX_TRUSTED_CEILING, ClaimTrustRules.sanitizedMax(100000));
        assertEquals(AddResult.LIMIT_REACHED, ClaimTrustRules.decideAdd(false, false, false, false, 1, 0));
    }
}
