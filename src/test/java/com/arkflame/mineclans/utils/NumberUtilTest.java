package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Number text shown to players: balances in K/M/B and one-decimal power and score. */
public class NumberUtilTest {

    @Test
    public void balancesBelowAThousandAreShownWhole() {
        assertEquals("999", NumberUtil.formatBalance(999));
        assertEquals("12.5", NumberUtil.formatBalance(12.5));
        assertEquals("0.5", NumberUtil.formatBalance(0.5));
    }

    @Test
    public void balancesUseTheirUnitSuffix() {
        assertEquals("1.5K", NumberUtil.formatBalance(1500));
        assertEquals("2M", NumberUtil.formatBalance(2_000_000));
        assertEquals("1.2B", NumberUtil.formatBalance(1_234_567_890));
    }

    @Test
    public void powerKeepsOneDecimal() {
        assertEquals("12.7", NumberUtil.formatPower(12.7));
        assertEquals("0.4", NumberUtil.formatPower(0.4));
    }

    @Test
    public void scoreKeepsOneDecimal() {
        assertEquals("12.7", NumberUtil.formatScore(12.7));
        assertEquals("3.3", NumberUtil.formatScore(3.25 + 0.05));
    }

    @Test
    public void wholeScoreHasNoTrailingDecimal() {
        assertEquals("12", NumberUtil.formatScore(12.0));
    }
}
