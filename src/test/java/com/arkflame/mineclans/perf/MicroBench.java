package com.arkflame.mineclans.perf;

import java.lang.management.ManagementFactory;
import java.util.function.IntToLongFunction;

/**
 * Helper for scoped micro-benchmarks run as JUnit tests. One component, about one simulated second of its own
 * calls, and loose ceilings so a regression is caught without making the build flaky on a busy machine.
 *
 * <p>Results are folded into {@link #SINK} so the JIT cannot discard the measured work.
 */
public final class MicroBench {
    /** Lookups or calls per measured run: about one second of one hot path for one player. */
    public static final int OPS = 100_000;

    /** Generous wall-clock ceiling for {@link #OPS} calls. A healthy run is a few milliseconds. */
    public static final long CEILING_NANOS = 2_000_000_000L;

    static volatile long SINK;

    private MicroBench() {
    }

    /** Runs {@code body} once as warm-up, then times {@link #OPS} calls and returns the elapsed nanoseconds. */
    public static long timeNanos(IntToLongFunction body) {
        long sink = 0;
        for (int i = 0; i < OPS / 10; i++) {
            sink ^= body.applyAsLong(i);
        }
        long start = System.nanoTime();
        for (int i = 0; i < OPS; i++) {
            sink ^= body.applyAsLong(i);
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        return elapsed;
    }

    /**
     * Bytes allocated on the calling thread while {@link #OPS} calls run, after warm-up. Returns -1 when the JVM
     * cannot report per-thread allocation, so the caller can skip the check instead of failing.
     */
    public static long allocatedBytes(IntToLongFunction body) {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (!(bean instanceof com.sun.management.ThreadMXBean)) {
            return -1L;
        }
        com.sun.management.ThreadMXBean sun = (com.sun.management.ThreadMXBean) bean;
        if (!sun.isThreadAllocatedMemorySupported()) {
            return -1L;
        }
        if (!sun.isThreadAllocatedMemoryEnabled()) {
            sun.setThreadAllocatedMemoryEnabled(true);
        }
        long threadId = Thread.currentThread().getId();
        long sink = 0;
        for (int i = 0; i < OPS / 10; i++) {
            sink ^= body.applyAsLong(i);
        }
        long before = sun.getThreadAllocatedBytes(threadId);
        for (int i = 0; i < OPS; i++) {
            sink ^= body.applyAsLong(i);
        }
        long after = sun.getThreadAllocatedBytes(threadId);
        SINK = sink;
        return after - before;
    }
}
