package com.arkflame.mineclans.buff;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Characterizes the timing rules of {@link ActiveBuff}. The constructor only stores its arguments, so the Bukkit
 * types may be null here; the timing methods never touch the server.
 */
public class ActiveBuffTest {

    private static ActiveBuff buffLasting(long durationMillis) {
        return new ActiveBuff(null, null, 0, (int) durationMillis, null);
    }

    @Test
    public void aFreshBuffIsActiveAndKeepsItsAmplifierAndDuration() {
        ActiveBuff buff = new ActiveBuff(null, null, 2, 60_000, null);
        assertTrue(buff.isActive());
        assertEquals(2, buff.getAmplifier());
        assertEquals(60_000, buff.getDuration());
        assertTrue(buff.getEndTimeStamp() > System.currentTimeMillis());
    }

    @Test
    public void remainingTicksAreWholeSecondsTimesTwenty() {
        ActiveBuff buff = buffLasting(60_000);
        long ticks = buff.getRemainingTicks();
        // About 60 s of remaining time, never more than the full duration in ticks.
        assertTrue("ticks=" + ticks, ticks <= 60 * 20 && ticks >= 59 * 20);
        assertEquals(0, ticks % 20);
    }

    @Test
    public void expiredBuffIsInactive() {
        ActiveBuff buff = buffLasting(-5_000);
        assertFalse(buff.isActive());
        assertTrue(buff.getRemainingMillis() < 0);
    }

    /**
     * Regression: an expired buff still in the faction's list reported negative remaining ticks, and the join
     * path handed that negative duration to a PotionEffect. Ticks must never go below zero.
     */
    @Test
    public void expiredBuffReportsZeroRemainingTicks() {
        assertEquals(0L, buffLasting(-5_000).getRemainingTicks());
        assertEquals(0L, buffLasting(0).getRemainingTicks());
    }
}
