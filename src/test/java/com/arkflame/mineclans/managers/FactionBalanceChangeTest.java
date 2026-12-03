package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

/** Balance arithmetic for clan deposits and withdrawals, including amounts floating point absorbs. */
public class FactionBalanceChangeTest {

    @Test
    public void amountAbsorbedByLargeBalanceDoesNotChangeIt() {
        assertFalse(FactionManager.wouldChangeBalance(1e12, 1e-10, true));
        assertFalse(FactionManager.wouldChangeBalance(1e12, 1e-10, false));
    }

    @Test
    public void ordinaryAmountsChangeTheBalance() {
        assertTrue(FactionManager.wouldChangeBalance(100.0, 0.01, true));
        assertTrue(FactionManager.wouldChangeBalance(100.0, 100.0, false));
        assertFalse(FactionManager.wouldChangeBalance(100.0, 100.01, false));
    }

    @Test
    public void nonFiniteAndNonPositiveAmountsNeverChangeIt() {
        double[] bad = {Double.NaN, Double.POSITIVE_INFINITY, 0.0, -1.0};
        for (double amount : bad) {
            assertFalse(FactionManager.wouldChangeBalance(100.0, amount, true));
            assertFalse(FactionManager.wouldChangeBalance(100.0, amount, false));
        }
    }

    @Test
    public void overflowToInfinityIsRefused() {
        assertFalse(FactionManager.wouldChangeBalance(Double.MAX_VALUE, Double.MAX_VALUE, true));
    }

    @Test
    public void depositAbsorbedByBalanceLeavesStoredBalanceUntouched() {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction faction = manager.createFaction(UUID.randomUUID(), "Absorb");
        assertTrue(manager.deposit(faction.getId(), 1e12));

        assertFalse(manager.deposit(faction.getId(), 1e-10));
        assertEquals(1e12, faction.getBalance(), 0);
        assertTrue(manager.deposit(faction.getId(), 5));
        assertEquals(1e12 + 5, faction.getBalance(), 0);
    }
}
