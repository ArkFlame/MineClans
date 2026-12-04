package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SlowChatRulesTest {
    @Test
    public void offAndZeroBothClearTheSlowMode() {
        assertEquals(0, SlowChatRules.parseSeconds("off"));
        assertEquals(0, SlowChatRules.parseSeconds("OFF"));
        assertEquals(0, SlowChatRules.parseSeconds("0"));
    }

    @Test
    public void wholeSecondsUpToTheMaximumAreAccepted() {
        assertEquals(30, SlowChatRules.parseSeconds("30"));
        assertEquals(SlowChatRules.MAX_SECONDS, SlowChatRules.parseSeconds(String.valueOf(SlowChatRules.MAX_SECONDS)));
    }

    @Test
    public void outOfRangeOrNonNumericInputIsRejected() {
        assertEquals(-1, SlowChatRules.parseSeconds(String.valueOf(SlowChatRules.MAX_SECONDS + 1)));
        assertEquals(-1, SlowChatRules.parseSeconds("-5"));
        assertEquals(-1, SlowChatRules.parseSeconds("abc"));
        assertEquals(-1, SlowChatRules.parseSeconds(""));
        assertEquals(-1, SlowChatRules.parseSeconds(null));
    }

    @Test
    public void nothingSentYetMeansNoWait() {
        assertEquals(0, SlowChatRules.remainingMillis(SlowChatRules.NEVER, 5_000, 10_000));
    }

    @Test
    public void aMessageInsideTheCooldownLeavesTheRemainingTime() {
        assertEquals(4_000, SlowChatRules.remainingMillis(1_000, 7_000, 10_000));
    }

    @Test
    public void theCooldownEndingExactlyNowAllowsTheMessage() {
        assertEquals(0, SlowChatRules.remainingMillis(1_000, 11_000, 10_000));
        assertEquals(0, SlowChatRules.remainingMillis(1_000, 20_000, 10_000));
    }

    @Test
    public void aZeroCooldownNeverBlocks() {
        assertEquals(0, SlowChatRules.remainingMillis(1_000, 1_000, 0));
    }

    @Test
    public void partialSecondsRoundUpForTheReply() {
        assertEquals(1, SlowChatRules.roundUpSeconds(1));
        assertEquals(2, SlowChatRules.roundUpSeconds(1_500));
        assertEquals(0, SlowChatRules.roundUpSeconds(0));
        assertTrue(SlowChatRules.roundUpSeconds(10_000) == 10);
    }
}
