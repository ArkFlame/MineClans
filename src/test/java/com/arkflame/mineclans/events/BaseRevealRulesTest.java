package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BaseRevealRulesTest {

    @Test
    public void onlyClansWithAHomeAreRevealable() {
        assertTrue(BaseRevealRules.isRevealable(true));
        assertFalse(BaseRevealRules.isRevealable(false));
    }

    @Test
    public void hintLineRoundsDownAndNeverGoesNegative() {
        assertEquals("Alpha home: 120 blocks", BaseRevealRules.hintLine("Alpha", 120.9));
        assertEquals("Beta home: 0 blocks", BaseRevealRules.hintLine("Beta", -3.0));
    }
}
