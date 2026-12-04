package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/**
 * Scoped micro-benchmarks for the chat and kill hot paths added since section 15 of PERFORMANCE.md. One component per
 * test, 1M calls each. The numbers are printed for PERFORMANCE.md section 16. The assertions are allocation floors and
 * a generous wall-clock ceiling, so the build does not flap on a busy machine.
 */
public class Section16MicroBenchTest {
    static final int CALLS = 1_000_000;
    static final long CEILING_NANOS = 10_000_000_000L;
    /** Keeps the JIT from discarding the measured work. */
    static volatile long SINK;

    interface Op {
        long run(int i);
    }

    /** Warm-up, then a timed run of {@link #CALLS} calls; returns nanoseconds per call. */
    static double nsPerCall(Op op) {
        return nsPerCall(op, CALLS);
    }

    /** As {@link #nsPerCall(Op)} with {@code calls} measured calls, for an operation too heavy for 1M. */
    static double nsPerCall(Op op, int calls) {
        long sink = 0;
        for (int i = 0; i < calls / 10; i++) {
            sink ^= op.run(i);
        }
        long start = System.nanoTime();
        for (int i = 0; i < calls; i++) {
            sink ^= op.run(i);
        }
        long elapsed = System.nanoTime() - start;
        SINK = sink;
        assertTrue("the calls must finish under the ceiling", elapsed < CEILING_NANOS);
        return elapsed / (double) calls;
    }

    /**
     * Slow chat on the held path: a player who has just sent is told to wait. Every message from a non-moderator in a
     * slow clan takes this path, so it must not allocate.
     */
    @Test
    public void slowChatHeldMessageNamesTheWaitWithoutAllocating() {
        UUID clan = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        SlowChatFeature.enabledCheck = () -> true;
        SlowChatFeature.set(clan, 30);
        SlowChatFeature.clearSendsForTests();
        long now = 1_000_000L;
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, now));

        double ns = nsPerCall(i -> SlowChatFeature.reserve(clan, player, false, now + 1));
        long allocated = MicroBench.allocatedBytes(i -> SlowChatFeature.reserve(clan, player, false, now + 1));
        SlowChatFeature.set(clan, 0);
        System.out.printf("PERF16 slow-chat held reserve: %.1f ns/call, %d B per 100k calls%n", ns, allocated);
        assertTrue("held slow-chat check must not allocate: " + allocated, allocated <= 0);
    }

    /**
     * Slow chat with 2000 players in the send map. The old code scanned the whole map on every message; this times that
     * scan alone, which is what each message paid before the prune throttle. 10k calls, because 1M scans of 2000
     * entries is a multi-second run on its own; the per-call figure is what matters.
     */
    @Test
    public void slowChatPruneScanCostWithManySenders() {
        Map<UUID, Long> senders = new ConcurrentHashMap<>();
        long now = 5_000_000L;
        for (int i = 0; i < 2_000; i++) {
            senders.put(UUID.randomUUID(), now - 1_000L);
        }
        double scanNs = nsPerCall(i -> {
            SlowChatFeature.pruneSent(senders, now + i);
            return senders.size();
        }, 10_000);
        System.out.printf("PERF16 slow-chat prune scan, 2000 senders (old per-message cost): %.1f ns/call%n", scanNs);
        assertEquals(2_000, senders.size());
    }

    /** Title placeholder on a cache hit: the lock-free read and the loaded check. */
    @Test
    public void titleCacheHitIsLockFree() {
        ClanTitleCache titles = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        titles.put(clan, "Champions");

        double getNs = nsPerCall(i -> titles.get(clan).length());
        double loadedNs = nsPerCall(i -> titles.isLoaded(clan) ? 1 : 0);
        long allocated = MicroBench.allocatedBytes(i -> titles.isLoaded(clan) ? 1 : 0);
        System.out.printf("PERF16 title cache hit: get %.1f ns/call, isLoaded %.1f ns/call, isLoaded %d B per 100k%n",
                getNs, loadedNs, allocated);
        assertTrue("a cache hit must not allocate: " + allocated, allocated <= 0);
    }

    /**
     * Kill milestone check per kill. The old code parsed the configured list on every kill; the cached lookup returns
     * the parsed list while the config object is the same one.
     */
    @Test
    public void killMilestoneCheckPerKill() {
        List<Object> configured = Collections.unmodifiableList(Arrays.asList(10, 25, 50, 100));
        KillMilestoneFeature.milestonesFor(null, configured);
        double oldParseNs = nsPerCall(i -> KillMilestoneRules.parse(configured).size());
        double cachedNs = nsPerCall(i -> KillMilestoneFeature.milestonesFor(null, configured).size());
        long allocated = MicroBench.allocatedBytes(i -> KillMilestoneFeature.milestonesFor(null, configured).size());
        System.out.printf("PERF16 kill milestone: old parse %.1f ns/kill, cached lookup %.1f ns/kill, cached %d B per 100k%n",
                oldParseNs, cachedNs, allocated);
        assertTrue("the cached milestone lookup must not allocate: " + allocated, allocated <= 0);
    }
}
