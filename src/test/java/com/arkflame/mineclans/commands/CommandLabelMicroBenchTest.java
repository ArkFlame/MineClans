package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Command label resolution (PERFORMANCE.md section 18). {@link CommandLabelRules#resolve} runs once per enable and
 * reload, not per command, so this test prints its cost to show it is not on a hot path. One component, 1M calls, a
 * generous ceiling only.
 */
public class CommandLabelMicroBenchTest {
    static final int CALLS = 1_000_000;
    static final long CEILING_NANOS = 10_000_000_000L;
    static volatile long SINK;

    @Test
    public void labelResolutionIsReloadOnlyAndWithinCeiling() {
        List<String> declared = Arrays.asList("f", "factions", "clan", "c");
        long sink = 0;
        for (int i = 0; i < CALLS / 10; i++) {
            sink ^= CommandLabelRules.resolve(declared, null, null).keep().size();
        }
        long start = System.nanoTime();
        for (int i = 0; i < CALLS; i++) {
            sink ^= CommandLabelRules.resolve(declared, null, null).keep().size();
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        System.out.printf("PERF18 command label resolve (reload only) %.1f ns/call%n", elapsed / (double) CALLS);
        assertTrue("1M label resolutions must finish under the ceiling", elapsed < CEILING_NANOS);
    }
}
