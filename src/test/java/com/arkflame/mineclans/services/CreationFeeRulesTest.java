package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.services.CreationFeeService.Charge;

public class CreationFeeRulesTest {

    @Test
    public void switchOffMeansFreeCreation() {
        assertEquals(Charge.FREE, CreationFeeService.decide(false, true, true));
        assertEquals(Charge.FREE, CreationFeeService.decide(false, false, false));
    }

    @Test
    public void missingEconomyBlocksCreationWhenFeeIsOn() {
        assertEquals(Charge.NO_ECONOMY, CreationFeeService.decide(true, false, true));
    }

    @Test
    public void creatorWhoCannotAffordTheFeeIsRefused() {
        assertEquals(Charge.INSUFFICIENT, CreationFeeService.decide(true, true, false));
    }

    @Test
    public void creatorWhoCanAffordItIsCharged() {
        assertEquals(Charge.PAID, CreationFeeService.decide(true, true, true));
    }

    @Test
    public void refundIsWhatWasRecordedWhenRefundsAreOn() {
        assertEquals(1000.0, CreationFeeService.refundFor("1000.0", true), 0.0);
        assertEquals(250.5, CreationFeeService.refundFor("250.5", true), 0.0);
    }

    @Test
    public void refundsAreOmittedWhenToggledOff() {
        assertEquals(0.0, CreationFeeService.refundFor("1000.0", false), 0.0);
    }

    @Test
    public void clanWithoutARecordedFeeGetsNothingBack() {
        assertEquals(0.0, CreationFeeService.refundFor(null, true), 0.0);
        assertEquals(0.0, CreationFeeService.refundFor("", true), 0.0);
    }

    @Test
    public void corruptOrNonPositiveRecordsGiveNothingBack() {
        assertEquals(0.0, CreationFeeService.refundFor("abc", true), 0.0);
        assertEquals(0.0, CreationFeeService.refundFor("-5", true), 0.0);
        assertEquals(0.0, CreationFeeService.refundFor("NaN", true), 0.0);
    }
}
