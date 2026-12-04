package com.arkflame.mineclans.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RadarGlowRulesTest {

    @Test
    public void eachRelationHasItsOwnTeam() {
        assertNotEquals(RadarGlowRules.teamName(RadarRules.Relation.MEMBER),
                RadarGlowRules.teamName(RadarRules.Relation.ALLY));
        assertNotEquals(RadarGlowRules.teamName(RadarRules.Relation.ALLY),
                RadarGlowRules.teamName(RadarRules.Relation.ENEMY));
    }

    @Test
    public void teamNamesFitTheLegacyLimit() {
        for (RadarRules.Relation relation : RadarRules.Relation.values()) {
            if (relation != RadarRules.Relation.IGNORE) {
                assertTrue(RadarGlowRules.teamName(relation).length() <= 16);
            }
        }
    }

    @Test
    public void ignoredRelationHasNoTeam() {
        assertEquals(null, RadarGlowRules.teamName(RadarRules.Relation.IGNORE));
    }

    @Test
    public void effectRefreshWaitsForTheInterval() {
        assertFalse(RadarGlowRules.refreshDue(1_000L, 2_999L, 2_000L));
        assertTrue(RadarGlowRules.refreshDue(1_000L, 3_000L, 2_000L));
    }

    @Test
    public void newlySeenTargetAlwaysRefreshes() {
        assertTrue(RadarGlowRules.refreshDue(Long.MIN_VALUE, 0L, 2_000L));
    }
}
