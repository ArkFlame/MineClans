package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.services.RenameRules.Charge;

public class RenameRulesTest {

    private static final long MINUTE = 60_000L;

    @Test
    public void aClanNeverRenamedIsNotInCooldown() {
        assertFalse(RenameRules.inCooldown(0L, 5L, MINUTE));
    }

    @Test
    public void theCooldownRunsForItsWholeWindow() {
        assertTrue(RenameRules.inCooldown(1_000L, 1_000L + MINUTE - 1, MINUTE));
        assertFalse(RenameRules.inCooldown(1_000L, 1_000L + MINUTE, MINUTE));
    }

    @Test
    public void aZeroCooldownNeverBlocks() {
        assertFalse(RenameRules.inCooldown(1_000L, 1_001L, 0L));
    }

    @Test
    public void aFreeRenameNeedsNoEconomy() {
        assertEquals(Charge.FREE, RenameRules.decideCharge(0, false, false));
        assertEquals(Charge.FREE, RenameRules.decideCharge(0, true, true));
    }

    @Test
    public void aPaidRenameNeedsAnEconomyAndTheFunds() {
        assertEquals(Charge.NO_ECONOMY, RenameRules.decideCharge(250, false, true));
        assertEquals(Charge.INSUFFICIENT, RenameRules.decideCharge(250, true, false));
        assertEquals(Charge.PAID, RenameRules.decideCharge(250, true, true));
    }

    @Test
    public void aBadCostIsTreatedAsFree() {
        assertEquals(0.0, RenameRules.cost(Double.NaN), 0.0);
        assertEquals(0.0, RenameRules.cost(Double.POSITIVE_INFINITY), 0.0);
        assertEquals(0.0, RenameRules.cost(-5), 0.0);
        assertEquals(12.5, RenameRules.cost(12.5), 0.0);
    }

    @Test
    public void aUniqueNameClashIsRecognisedByCodeOrMessage() {
        assertTrue(RenameRules.isNameClash("23000", "Duplicate entry 'Red' for key 'name'"));
        assertTrue(RenameRules.isNameClash("19", "UNIQUE constraint failed: factions.name"));
        assertFalse(RenameRules.isNameClash("08001", "Communications link failure"));
        assertFalse(RenameRules.isNameClash(null, null));
    }
}
