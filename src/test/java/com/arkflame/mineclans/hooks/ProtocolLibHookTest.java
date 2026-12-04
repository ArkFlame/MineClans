package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProtocolLibHookTest {

    /** Servers with the BlockData API (1.13+) must never take the legacy numeric-data path. */
    @Test
    public void blockDataApiPresenceDecidesLegacyRestore() {
        assertFalse(ProtocolLibHook.legacyBlockData(true));
        assertTrue(ProtocolLibHook.legacyBlockData(false));
    }

    @Test
    public void classProbeFindsOnlyClassesThatExist() {
        assertTrue(ProtocolLibHook.hasClass("java.lang.String"));
        assertFalse(ProtocolLibHook.hasClass("org.example.DoesNotExist"));
    }
}
