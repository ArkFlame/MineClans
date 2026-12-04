package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

    /**
     * Full matrix: every combination of self, member, enemy and already-trusted, against counts below, at and above
     * the limit, for a few limits. The expected answer is written out independently of decideAdd's order.
     */
    @Test
    public void fullDecisionMatrixMatchesTheWrittenRule() {
        int[] limits = {1, 2, 25};
        for (int bits = 0; bits < 16; bits++) {
            boolean self = (bits & 1) != 0;
            boolean member = (bits & 2) != 0;
            boolean enemy = (bits & 4) != 0;
            boolean already = (bits & 8) != 0;
            for (int limit : limits) {
                for (int count : new int[] {0, limit - 1, limit, limit + 3}) {
                    if (count < 0) continue;
                    AddResult expected;
                    if (self) expected = AddResult.SELF;
                    else if (member) expected = AddResult.MEMBER;
                    else if (enemy) expected = AddResult.ENEMY;
                    else if (already) expected = AddResult.ALREADY_TRUSTED;
                    else if (count >= limit) expected = AddResult.LIMIT_REACHED;
                    else expected = AddResult.ADDED;
                    assertEquals("self=" + self + " member=" + member + " enemy=" + enemy + " already=" + already
                            + " count=" + count + " limit=" + limit,
                            expected, ClaimTrustRules.decideAdd(self, member, enemy, already, count, limit));
                }
            }
        }
    }

    /** Enemy is declared one side at a time: either direction alone is enough, and neither is not an enemy. */
    @Test
    public void enemyIsEitherDirection() {
        assertFalse(ClaimTrustRules.enemyEitherWay(false, false));
        assertTrue(ClaimTrustRules.enemyEitherWay(true, false));
        assertTrue(ClaimTrustRules.enemyEitherWay(false, true));
        assertTrue(ClaimTrustRules.enemyEitherWay(true, true));
    }

    /** An owner that declared the actor's clan an enemy gets FALSE whatever is cached; otherwise the cache passes. */
    @Test
    public void ownerDeclaredEnemyOverridesAnyCachedGrant() {
        for (Boolean cached : new Boolean[] {null, Boolean.FALSE, Boolean.TRUE}) {
            assertEquals(Boolean.FALSE, ClaimTrustRules.trustAnswer(true, cached));
            assertEquals(cached, ClaimTrustRules.trustAnswer(false, cached));
        }
    }
}
