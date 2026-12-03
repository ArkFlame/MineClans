package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.services.WarService.RewardMode;

public class WarServiceTest {

    @Test
    public void winnerIsTheSideWithMoreKillsAndTiesAreDraws() {
        assertEquals(1, WarService.winnerSide(5, 2));
        assertEquals(-1, WarService.winnerSide(1, 4));
        assertEquals(0, WarService.winnerSide(3, 3));
    }

    @Test
    public void zeroKillLimitDisablesTheRule() {
        assertFalse(WarService.killLimitReached(100, 0));
        assertFalse(WarService.killLimitReached(9, 10));
        assertTrue(WarService.killLimitReached(10, 10));
    }

    @Test
    public void durationTimerOnlyFiresAfterTheConfiguredHours() {
        long start = 1_000_000L;
        long hour = 3_600_000L;
        assertFalse(WarService.expired(start, start + 2 * hour - 1, 2));
        assertTrue(WarService.expired(start, start + 2 * hour, 2));
        assertFalse(WarService.expired(start, start + 999 * hour, 0));
    }

    @Test
    public void percentRewardIsTakenFromTheLoserBankAndCapped() {
        assertEquals(10.0, WarService.rewardAmount(RewardMode.PERCENT, 10.0, 0.0, 100.0), 1e-9);
        assertEquals(0.0, WarService.rewardAmount(RewardMode.PERCENT, 0.0, 0.0, 100.0), 1e-9);
        assertEquals(100.0, WarService.rewardAmount(RewardMode.PERCENT, 250.0, 0.0, 100.0), 1e-9);
    }

    @Test
    public void fixedRewardIsCappedAtTheLoserBalance() {
        assertEquals(40.0, WarService.rewardAmount(RewardMode.FIXED, 0.0, 40.0, 100.0), 1e-9);
        assertEquals(35.0, WarService.rewardAmount(RewardMode.FIXED, 0.0, 40.0, 35.0), 1e-9);
        assertEquals(0.0, WarService.rewardAmount(RewardMode.FIXED, 0.0, -5.0, 100.0), 1e-9);
    }

    @Test
    public void emptyOrInvalidBanksPayNothing() {
        assertEquals(0.0, WarService.rewardAmount(RewardMode.PERCENT, 10.0, 0.0, 0.0), 1e-9);
        assertEquals(0.0, WarService.rewardAmount(RewardMode.FIXED, 10.0, 0.0, Double.NaN), 1e-9);
    }

    @Test
    public void rewardModeFallsBackToPercent() {
        assertEquals(RewardMode.FIXED, WarService.parseRewardMode("fixed"));
        assertEquals(RewardMode.PERCENT, WarService.parseRewardMode("nonsense"));
        assertEquals(RewardMode.PERCENT, WarService.parseRewardMode(null));
    }

    @Test
    public void settlementIdIsStableAndSymmetricForOnePairAndStart() {
        java.util.UUID a = java.util.UUID.fromString("11111111-1111-1111-1111-111111111111");
        java.util.UUID b = java.util.UUID.fromString("22222222-2222-2222-2222-222222222222");
        String first = WarService.settlementId(a, b, 1000L);
        assertEquals(first, WarService.settlementId(b, a, 1000L));
        assertEquals(first, WarService.settlementId(a, b, 1000L));
        assertFalse(first.equals(WarService.settlementId(a, b, 2000L)));
        assertEquals(36, first.length());
    }
}
