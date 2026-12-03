package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ClanStatsTest {
    @Test
    public void ratioHasTwoDecimalsAndUsesKillsWhenNoDeaths() {
        assertEquals("1.50", ClanStats.ratio(3, 2));
        assertEquals("0.33", ClanStats.ratio(1, 3));
        assertEquals("4.00", ClanStats.ratio(4, 0));
        assertEquals("0.00", ClanStats.ratio(0, 0));
    }

    @Test
    public void ratioNeverShowsNegativeCounts() {
        assertEquals("0.00", ClanStats.ratio(-5, 2));
        assertEquals("0.00", ClanStats.ratio(-5, 0));
    }

    @Test
    public void moneyUsesFixedTwoDecimalsAndNoNegativeBalance() {
        assertEquals("1234.50", ClanStats.money(1234.5));
        assertEquals("0.00", ClanStats.money(-10));
        assertEquals("0.00", ClanStats.money(0));
    }

    @Test
    public void countOnlineCountsOnlyTrueEntries() {
        assertEquals(0, ClanStats.countOnline());
        assertEquals(0, ClanStats.countOnline(false, false));
        assertEquals(2, ClanStats.countOnline(true, false, true));
    }
}
