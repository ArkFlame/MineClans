package com.arkflame.mineclans.utils;

import java.util.concurrent.Callable;
import java.util.function.LongConsumer;

/**
 * Bounded retry with exponential backoff. The delay math is pure so it can be tested without a server.
 */
public final class RetryPolicy {
    private RetryPolicy() {
    }

    /**
     * Delay to wait after {@code failedAttempts} failed tries (1-based). Doubles from {@code baseMillis}
     * and is capped at {@code maxMillis}. Returns 0 when there is nothing to wait for.
     */
    public static long delayMillis(int failedAttempts, long baseMillis, long maxMillis) {
        if (failedAttempts < 1 || baseMillis <= 0 || maxMillis <= 0) return 0;
        long cap = Math.min(baseMillis, maxMillis);
        int shift = Math.min(failedAttempts - 1, 62);
        // Avoid overflow: if the shifted value would exceed the cap, the cap is the answer.
        if (shift >= 62 || cap > (maxMillis >> shift)) return maxMillis;
        return Math.min(maxMillis, cap << shift);
    }

    /**
     * Runs {@code action} up to {@code maxAttempts} times. Failures before the last attempt wait
     * {@link #delayMillis} through {@code sleeper}; the last failure is rethrown.
     */
    public static <T> T run(int maxAttempts, long baseMillis, long maxMillis, LongConsumer sleeper,
            Callable<T> action) throws Exception {
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be at least 1");
        for (int attempt = 1; ; attempt++) {
            try {
                return action.call();
            } catch (Exception error) {
                if (attempt >= maxAttempts) throw error;
                sleeper.accept(delayMillis(attempt, baseMillis, maxMillis));
            }
        }
    }

    /** Thread.sleep that keeps the interrupt flag set and reports it as an unchecked failure. */
    public static void sleep(long millis) {
        if (millis <= 0) return;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to retry", error);
        }
    }
}
