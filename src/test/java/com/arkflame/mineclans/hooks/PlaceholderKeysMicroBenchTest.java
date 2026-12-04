package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;

import org.junit.Test;

import com.arkflame.mineclans.hooks.FactionPlaceholders.PlaceholderFacts;

/**
 * Per-key placeholder cost for the keys a scoreboard or chat format refreshes (PERFORMANCE.md section 18). One
 * component per test run, 1M calls per key. The facts source is a constant-answer proxy, so the numbers are the
 * resolver's own routing, the substring work and the upgrade-name lookup. The table weights each key by an assumed
 * refresh rate of one read per second, so the shares rank the keys; they are not a server profile.
 */
public class PlaceholderKeysMicroBenchTest {
    static final int CALLS = 1_000_000;
    static final long CEILING_NANOS = 10_000_000_000L;
    static volatile long SINK;

    /** The keys a scoreboard line and a chat format read most, one entry per family. */
    static final String[] KEYS = {
        "power", "online", "tasks", "name", "prefix", "title", "leaderboard_3", "upgrade_member_cap",
        "quest_progress_daily", "unknown_thing",
    };

    static PlaceholderFacts constantFacts() {
        return (PlaceholderFacts) Proxy.newProxyInstance(
                PlaceholderFacts.class.getClassLoader(),
                new Class<?>[] {PlaceholderFacts.class},
                (proxy, method, args) -> method.getReturnType() == String.class ? "v" : null);
    }

    static double nsPerKey(String key, PlaceholderFacts facts) {
        long sink = 0;
        for (int i = 0; i < CALLS / 10; i++) {
            String v = FactionPlaceholders.resolve(key, facts);
            sink ^= v == null ? 0 : v.length();
        }
        long start = System.nanoTime();
        for (int i = 0; i < CALLS; i++) {
            String v = FactionPlaceholders.resolve(key, facts);
            sink ^= v == null ? 0 : v.length();
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        assertTrue("1M resolutions of " + key + " must finish under the ceiling", elapsed < CEILING_NANOS);
        return elapsed / (double) CALLS;
    }

    @Test
    public void everyScoreboardKeyResolvesWithinCeilingAndPrintsItsShare() {
        PlaceholderFacts facts = constantFacts();
        double[] ns = new double[KEYS.length];
        double total = 0;
        for (int k = 0; k < KEYS.length; k++) {
            ns[k] = nsPerKey(KEYS[k], facts);
            total += ns[k];
        }
        for (int k = 0; k < KEYS.length; k++) {
            System.out.printf("PERF18 placeholder %-22s %6.1f ns/call  share %5.1f%%%n", KEYS[k], ns[k],
                    100.0 * ns[k] / total);
        }
        System.out.printf("PERF18 placeholder total (one read of each key) %.1f ns%n", total);
        assertNotNull(FactionPlaceholders.resolve("power", facts));
    }
}
