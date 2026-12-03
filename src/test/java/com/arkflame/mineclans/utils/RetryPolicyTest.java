package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class RetryPolicyTest {
    @Test
    public void backoffDoublesFromBaseAndCapsAtMax() {
        assertEquals(200L, RetryPolicy.delayMillis(1, 200L, 2000L));
        assertEquals(400L, RetryPolicy.delayMillis(2, 200L, 2000L));
        assertEquals(800L, RetryPolicy.delayMillis(3, 200L, 2000L));
        assertEquals(1600L, RetryPolicy.delayMillis(4, 200L, 2000L));
        assertEquals(2000L, RetryPolicy.delayMillis(5, 200L, 2000L));
    }

    @Test
    public void backoffNeverOverflowsForLargeAttemptCounts() {
        assertEquals(2000L, RetryPolicy.delayMillis(1000, 200L, 2000L));
        assertEquals(Long.MAX_VALUE, RetryPolicy.delayMillis(70, 1L, Long.MAX_VALUE));
        assertEquals(5000L, RetryPolicy.delayMillis(40, Long.MAX_VALUE / 2, 5000L));
    }

    @Test
    public void noWaitForNonPositiveInputs() {
        assertEquals(0L, RetryPolicy.delayMillis(0, 200L, 2000L));
        assertEquals(0L, RetryPolicy.delayMillis(-3, 200L, 2000L));
        assertEquals(0L, RetryPolicy.delayMillis(1, 0L, 2000L));
        assertEquals(0L, RetryPolicy.delayMillis(1, 200L, 0L));
    }

    @Test
    public void returnsFirstSuccessWithoutSleeping() throws Exception {
        List<Long> sleeps = new ArrayList<>();
        String result = RetryPolicy.run(4, 200L, 2000L, sleeps::add, () -> "ok");
        assertEquals("ok", result);
        assertTrue(sleeps.isEmpty());
    }

    @Test
    public void retriesWithBackoffUntilSuccess() throws Exception {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        String result = RetryPolicy.run(4, 200L, 2000L, sleeps::add, () -> {
            if (calls.incrementAndGet() < 3) throw new IllegalStateException("transient");
            return "saved";
        });
        assertEquals("saved", result);
        assertEquals(3, calls.get());
        assertEquals(Arrays.asList(200L, 400L), sleeps);
    }

    @Test
    public void givesUpAfterMaxAttemptsAndRethrowsLastFailure() {
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        try {
            RetryPolicy.run(3, 100L, 1000L, sleeps::add, () -> {
                throw new IllegalStateException("attempt " + calls.incrementAndGet());
            });
            fail("expected the last failure");
        } catch (Exception expected) {
            assertEquals("attempt 3", expected.getMessage());
        }
        assertEquals(3, calls.get());
        // No wait after the final attempt.
        assertEquals(Arrays.asList(100L, 200L), sleeps);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroAttempts() throws Exception {
        RetryPolicy.run(0, 100L, 1000L, ms -> { }, () -> "never");
    }
}
