package com.arkflame.mineclans.api;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Kill-farming guard for war kills and the death power rule. No server needed. */
public class ClanCombatRulesTest {

    @Test
    public void warKillNeedsAnEnemyAndANewClanKill() {
        assertTrue(ClanCombatRules.isWarKill(true, true));
        assertFalse(ClanCombatRules.isWarKill(true, false));
        assertFalse(ClanCombatRules.isWarKill(false, true));
        assertFalse(ClanCombatRules.isWarKill(false, false));
    }

    /**
     * Regression: a second member killing the same enemy player was counted as a war kill even though the clan kill
     * tally rejected the victim as already counted. Rotating members could farm war score this way.
     */
    @Test
    public void repeatVictimOfTheSameClanIsNotAWarKillAgain() {
        assertFalse(ClanCombatRules.isWarKill(true, false));
    }

    @Test
    public void deathChangesClanPowerOnlyForAPositiveLossInAClan() {
        assertTrue(ClanCombatRules.powerLossRefreshesFaction(2.0, true));
        assertFalse(ClanCombatRules.powerLossRefreshesFaction(0.0, true));
        assertFalse(ClanCombatRules.powerLossRefreshesFaction(-1.0, true));
        assertFalse(ClanCombatRules.powerLossRefreshesFaction(2.0, false));
    }
}
