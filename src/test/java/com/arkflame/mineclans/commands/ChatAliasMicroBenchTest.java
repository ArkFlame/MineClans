package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertTrue;

import java.util.Set;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/**
 * Per-call cost of the {@code /c} routing check, which runs on every typed {@code /c} line. One million calls, with a
 * default allow-list (15 words). The lower-case word is the common typing; the mixed-case word checks the lower-casing.
 */
public class ChatAliasMicroBenchTest {
    static final int CALLS = 1_000_000;
    static volatile long SINK;

    @Test
    public void aliasRoutingCheckPerCall() {
        Set<String> allowed = ChatAliasRules.allowList(null);
        Set<String> blocked = ChatAliasRules.blockList(null);

        double lower = nsPerCall(i -> ChatAliasRules.dispatches(true, ChatAliasRules.Mode.SMART, allowed, blocked,
                "info", true, null, false) ? 1 : 0);
        double mixed = nsPerCall(i -> ChatAliasRules.dispatches(true, ChatAliasRules.Mode.SMART, allowed, blocked,
                "Info", true, "x", true) ? 1 : 0);
        double chat = nsPerCall(i -> ChatAliasRules.dispatches(true, ChatAliasRules.Mode.SMART, allowed, blocked,
                "hello", false, "x", true) ? 1 : 0);
        long allocated = MicroBench.allocatedBytes(i -> ChatAliasRules.dispatches(true, ChatAliasRules.Mode.SMART,
                allowed, blocked, "info", true, null, false) ? 1 : 0);
        System.out.printf("PERF16 alias routing: allow-listed lower %.1f ns/call, mixed case %.1f ns/call, chat word %.1f"
                + " ns/call, lower alloc %d B per 100k%n", lower, mixed, chat, allocated);
        assertTrue("the lower-case routing check must not allocate: " + allocated, allocated <= 0);
    }

    interface Op {
        long run(int i);
    }

    private static double nsPerCall(Op op) {
        long sink = 0;
        for (int i = 0; i < CALLS / 10; i++) {
            sink ^= op.run(i);
        }
        long start = System.nanoTime();
        for (int i = 0; i < CALLS; i++) {
            sink ^= op.run(i);
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        return elapsed / (double) CALLS;
    }
}
