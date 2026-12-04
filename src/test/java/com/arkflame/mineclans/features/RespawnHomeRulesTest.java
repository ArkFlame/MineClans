package com.arkflame.mineclans.features;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RespawnHomeRulesTest {
    @Test
    public void enabledWithAUsableHomeRespawnsAtHome() {
        assertTrue(RespawnHomeRules.useClanHome(true, false, true, true, true));
    }

    @Test
    public void disabledFeatureNeverOverridesTheRespawn() {
        assertFalse(RespawnHomeRules.useClanHome(false, false, true, true, true));
    }

    @Test
    public void aPlayersOwnBedOrAnchorSpawnIsKept() {
        assertFalse(RespawnHomeRules.useClanHome(true, true, true, true, true));
    }

    @Test
    public void aClanWithoutAHomeKeepsTheDefaultRespawn() {
        assertFalse(RespawnHomeRules.useClanHome(true, false, false, true, true));
    }

    @Test
    public void aHomeSavedOnAnotherServerIsIgnored() {
        assertFalse(RespawnHomeRules.useClanHome(true, false, true, false, true));
    }

    @Test
    public void aHomeInAnUnloadedWorldFallsBackToTheDefaultRespawn() {
        assertFalse(RespawnHomeRules.useClanHome(true, false, true, true, false));
    }

    @Test
    public void defaultRespawnIsKeptWhenEveryConditionFails() {
        assertFalse(RespawnHomeRules.useClanHome(false, true, false, false, false));
    }
}
