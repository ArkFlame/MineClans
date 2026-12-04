package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/**
 * Scoped micro-benchmarks for the clan and global chat decoration path (PERFORMANCE.md section 18). One component per
 * test, 1M calls each. A chat line pays one {@link ChatFormat#render} and, when a Vault chat plugin set the format,
 * one {@link ChatFormat#insertBeforeName}. The printed {@code PERF18} lines feed the composition table.
 */
public class ChatFormatMicroBenchTest {
    static final int CALLS = 1_000_000;
    static final long CEILING_NANOS = 10_000_000_000L;
    static volatile long SINK;

    static final String CLAN_TEMPLATE = "{clan_tag} {clan_rank}{player}{suffix}: {message}";
    static final String GLOBAL_TEMPLATE = "[{world}] {prefix}{player}{suffix}: {message}";

    static double nsPerCall(java.util.function.IntToLongFunction op) {
        long sink = 0;
        for (int i = 0; i < CALLS / 10; i++) {
            sink ^= op.applyAsLong(i);
        }
        long start = System.nanoTime();
        for (int i = 0; i < CALLS; i++) {
            sink ^= op.applyAsLong(i);
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        assertTrue("the calls must finish under the ceiling", elapsed < CEILING_NANOS);
        return elapsed / (double) CALLS;
    }

    static Map<String, String> values() {
        Map<String, String> values = new HashMap<>();
        values.put("clan_tag", "[Clan]");
        values.put("clan_rank", "Leader ");
        values.put("player", "Steve");
        values.put("suffix", "");
        values.put("message", "hello there, how is the base doing today?");
        values.put("world", "world");
        values.put("prefix", "&7");
        return values;
    }

    @Test
    public void chatDecorationComposition() {
        Map<String, String> values = values();
        ChatFormat.render(CLAN_TEMPLATE, values);
        double clanNs = nsPerCall(i -> ChatFormat.render(CLAN_TEMPLATE, values).length());
        double globalNs = nsPerCall(i -> ChatFormat.render(GLOBAL_TEMPLATE, values).length());
        double tagNs = nsPerCall(i -> ChatFormat.insertBeforeName("%1$s: %2$s", "[Tag]").length());
        long clanBytes = MicroBench.allocatedBytes(i -> ChatFormat.render(CLAN_TEMPLATE, values).length());
        long tagBytes = MicroBench.allocatedBytes(i -> ChatFormat.insertBeforeName("%1$s: %2$s", "[Tag]").length());

        double total = clanNs + tagNs;
        System.out.printf("PERF18 chat render clan %.1f ns/call, global %.1f ns/call%n", clanNs, globalNs);
        System.out.printf("PERF18 chat insertBeforeName %.1f ns/call%n", tagNs);
        System.out.printf("PERF18 chat share per line: render clan %.1f%%, insertBeforeName %.1f%%%n",
                100.0 * clanNs / total, 100.0 * tagNs / total);
        System.out.printf("PERF18 chat allocation per 100k: render clan %d B, insertBeforeName %d B%n", clanBytes,
                tagBytes);
        assertEquals("[Clan] Leader Steve: hello there, how is the base doing today?",
                ChatFormat.render(CLAN_TEMPLATE, values));
    }
}
