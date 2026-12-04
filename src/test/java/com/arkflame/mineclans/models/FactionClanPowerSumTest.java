package com.arkflame.mineclans.models;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

/** Clan total power is the sum of member powers; fractional member power must not be truncated per member. */
public class FactionClanPowerSumTest {

    @Test
    public void fractionalMemberPowerIsSummedBeforeTruncation() {
        // Regression: summing into an int truncated each member: 1.5 + 1.5 gave 2 instead of 3
        assertEquals(3, Faction.sumMemberPower(Arrays.asList(1.5, 1.5)));
    }

    @Test
    public void wholeNumbersAndEmptyClans() {
        assertEquals(7, Faction.sumMemberPower(Arrays.asList(2.0, 5.0)));
        assertEquals(0, Faction.sumMemberPower(Collections.<Double>emptyList()));
    }
}
