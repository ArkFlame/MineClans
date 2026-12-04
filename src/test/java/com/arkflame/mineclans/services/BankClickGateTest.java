package com.arkflame.mineclans.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class BankClickGateTest {
    @Test
    public void aSecondClickWhileTheFirstIsInFlightIsRefused() {
        BankClickGate gate = new BankClickGate();
        UUID player = UUID.randomUUID();

        assertTrue(gate.tryBegin(player));
        assertFalse("a double click must not start a second withdraw", gate.tryBegin(player));
        assertTrue(gate.isInFlight(player));
    }

    @Test
    public void theSlotReopensOnlyAfterEnd() {
        BankClickGate gate = new BankClickGate();
        UUID player = UUID.randomUUID();
        gate.tryBegin(player);

        gate.end(player);

        assertFalse(gate.isInFlight(player));
        assertTrue(gate.tryBegin(player));
    }

    @Test
    public void playersDoNotBlockEachOther() {
        BankClickGate gate = new BankClickGate();

        assertTrue(gate.tryBegin(UUID.randomUUID()));
        assertTrue(gate.tryBegin(UUID.randomUUID()));
    }

    @Test
    public void endWithoutBeginIsHarmless() {
        new BankClickGate().end(UUID.randomUUID());
    }
}
