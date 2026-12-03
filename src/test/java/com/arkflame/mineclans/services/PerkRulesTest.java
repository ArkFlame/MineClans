package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PerkRulesTest {

    private static final long NOW = 10_000_000L;
    private static final long HOUR = 3_600_000L;

    @Test
    public void purchaseOfNewPerkStartsFromNow() {
        assertEquals(NOW + HOUR, PerkRules.expiryAfterPurchase(NOW, null, HOUR));
    }

    @Test
    public void purchaseWhileActiveExtendsFromCurrentExpiry() {
        long current = NOW + 30 * 60_000L;
        assertEquals(current + HOUR, PerkRules.expiryAfterPurchase(NOW, current, HOUR));
    }

    @Test
    public void purchaseAfterLapseStartsFromNowNotFromOldExpiry() {
        long lapsed = NOW - 5 * 60_000L;
        assertEquals(NOW + HOUR, PerkRules.expiryAfterPurchase(NOW, lapsed, HOUR));
    }

    @Test
    public void ownershipIsStrictlyBeforeExpiry() {
        assertTrue(PerkRules.isOwned(NOW + 1, NOW));
        assertFalse(PerkRules.isOwned(NOW, NOW));
        assertFalse(PerkRules.isOwned(null, NOW));
    }

    @Test
    public void remainingMinutesRoundsUpAndClampsAtZero() {
        assertEquals(1, PerkRules.remainingMinutes(NOW + 1, NOW));
        assertEquals(1, PerkRules.remainingMinutes(NOW + 60_000L, NOW));
        assertEquals(2, PerkRules.remainingMinutes(NOW + 60_001L, NOW));
        assertEquals(0, PerkRules.remainingMinutes(NOW - 1, NOW));
        assertEquals(0, PerkRules.remainingMinutes(null, NOW));
    }

    @Test
    public void affordableWhenBalanceCoversPriceExactly() {
        assertTrue(PerkRules.canAfford(500.0, 500.0));
        assertFalse(PerkRules.canAfford(499.99, 500.0));
    }

    @Test
    public void failedLoadMustNotRetriggerPurchase() {
        // Regression: a failed load used to re-enter purchase, which loads again: an unbounded DB retry loop.
        assertFalse(PerkRules.retryPurchaseAfterLoad(false));
        assertTrue(PerkRules.retryPurchaseAfterLoad(true));
    }
}
