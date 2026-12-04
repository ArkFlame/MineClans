package com.arkflame.mineclans.providers.redis;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The subscriber reconnects with a capped exponential delay, so a Redis outage does not produce a severe log line
 * and a socket attempt every second for as long as it lasts.
 */
public class RedisReconnectBackoffTest {

    @Test
    public void firstRetryWaitsOneSecond() {
        assertEquals(1000L, RedisJedis.nextReconnectDelay(0L));
    }

    @Test
    public void delayDoublesUntilTheCap() {
        long delay = RedisJedis.nextReconnectDelay(0L);
        long[] expected = {2000L, 4000L, 8000L, 16000L, 30000L, 30000L};
        for (long want : expected) {
            delay = RedisJedis.nextReconnectDelay(delay);
            assertEquals(want, delay);
        }
    }

    @Test
    public void neverExceedsTheCapEvenFromALargeValue() {
        assertEquals(30000L, RedisJedis.nextReconnectDelay(Long.MAX_VALUE / 2));
    }
}
