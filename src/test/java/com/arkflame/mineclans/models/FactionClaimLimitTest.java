package com.arkflame.mineclans.models;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FactionClaimLimitTest {

    @Test
    public void powerCapUpgradeRaisesLimitWhenEnabled() {
        // 40 base + 10 upgrade chunks, power is high enough not to cap it.
        assertEquals(50, Faction.claimLimit(200, 10L, true));
    }

    @Test
    public void powerCapUpgradeIsIgnoredWhenDisabled() {
        assertEquals(40, Faction.claimLimit(200, 10L, false));
    }

    @Test
    public void powerStillCapsTheLimitWhenUpgradeRaisesIt() {
        assertEquals(45, Faction.claimLimit(45, 10L, true));
    }

    @Test
    public void powerStillCapsTheLimitWhenUpgradeIsIgnored() {
        assertEquals(30, Faction.claimLimit(30, 10L, false));
    }

    @Test
    public void disabledPowerGivesThePlainHardCapWhateverThePowerIs() {
        // power.enabled=false: power never caps the limit, so the Power Cap upgrade still raises the hard cap.
        assertEquals(50, Faction.claimLimit(3, 10L, true, false));
        assertEquals(40, Faction.claimLimit(-500, 0L, true, false));
        assertEquals(40, Faction.claimLimit(0, 0L, false, false));
    }

    @Test
    public void enabledPowerOverloadMatchesTheOriginalRule() {
        assertEquals(Faction.claimLimit(30, 10L, false), Faction.claimLimit(30, 10L, false, true));
        assertEquals(Faction.claimLimit(200, 10L, true), Faction.claimLimit(200, 10L, true, true));
    }

    @Test
    public void noUpgradeGivesTheBaseCapEitherWay() {
        assertEquals(40, Faction.claimLimit(500, 0L, true));
        assertEquals(40, Faction.claimLimit(500, 0L, false));
    }
}
