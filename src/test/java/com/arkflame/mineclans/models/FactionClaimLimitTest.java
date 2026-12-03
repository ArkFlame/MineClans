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
    public void noUpgradeGivesTheBaseCapEitherWay() {
        assertEquals(40, Faction.claimLimit(500, 0L, true));
        assertEquals(40, Faction.claimLimit(500, 0L, false));
    }
}
