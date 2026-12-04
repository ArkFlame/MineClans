package com.arkflame.mineclans.perf;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.lang.management.ManagementFactory;
import java.util.Random;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.radar.RadarRules;
import com.arkflame.mineclans.radar.RadarSnapshot;
import com.arkflame.mineclans.radar.RadarTopK;

/**
 * Scoped benchmark for the radar hot path: one second of simulated radar at 100 viewers against 100 players, at the
 * default 10-tick interval (two passes per second for a 20-tick second, so 20 passes of 100 viewers). It times the
 * production kernel ({@link RadarTopK#consider}), change detection and line build, plus the snapshot comparison done
 * for every player on each pass. Reports phase shares, not absolute numbers, and checks that the candidate scan and
 * change detection do not allocate per candidate.
 */
public class RadarMicroBenchTest {
    private static final int VIEWERS = 100;
    private static final int PLAYERS = 100;
    /**
     * Passes per measured run. The radar.yml default is one pass per 10 ticks (two per second), so 20 passes is a
     * 10x stress case. It keeps the timed window long enough to read composition shares without absolute numbers.
     */
    private static final int PASSES = 20;
    private static final double RADIUS_SQ = 40.0 * 40.0;
    private static final long CLANS = 10;

    @Test
    public void oneSecondOfHundredViewersAgainstHundredPlayers() {
        UUID world = new UUID(0L, 7L);
        Random random = new Random(42L);
        RadarSnapshot[] snapshots = new RadarSnapshot[PLAYERS];
        RadarTopK[] tops = new RadarTopK[VIEWERS];
        RadarTopK.AllyLookup[] allies = new RadarTopK.AllyLookup[VIEWERS];
        UUID[] clans = new UUID[PLAYERS];
        for (int i = 0; i < PLAYERS; i++) {
            UUID id = new UUID(0L, i + 1L);
            clans[i] = new UUID(2L, i % CLANS);
            snapshots[i] = new RadarSnapshot(id, "player" + i, world, random.nextDouble() * 160,
                    64, random.nextDouble() * 160, clans[i], 0);
        }
        for (int v = 0; v < VIEWERS; v++) {
            tops[v] = new RadarTopK();
            final long mine = v % CLANS;
            // Clan k is allied with clan k+1, so each viewer sees allies as well as members and enemies.
            allies[v] = clan -> clan.getLeastSignificantBits() == (mine + 1) % CLANS;
        }

        long scanNanos = 0;
        long prepareNanos = 0;
        long buildNanos = 0;
        long compareNanos = 0;
        int linesBuilt = 0;

        // Warm-up: one pass so the JIT compiles the scan before anything is timed.
        runPass(snapshots, tops, allies, world, clans, 0);

        for (int pass = 0; pass < PASSES; pass++) {
            for (int v = 0; v < VIEWERS; v++) {
                RadarSnapshot viewer = snapshots[v];
                RadarTopK top = tops[v];
                long t0 = System.nanoTime();
                top.clear();
                for (RadarSnapshot other : snapshots) {
                    RadarTopK.consider(top, other, viewer.getPlayerId(), world, viewer.getX(), viewer.getY(),
                            viewer.getZ(), RADIUS_SQ, clans[v], allies[v], true, false);
                }
                long t1 = System.nanoTime();
                boolean changed = top.prepare((pass * 17 + v) % 360 - 180);
                long t2 = System.nanoTime();
                scanNanos += t1 - t0;
                prepareNanos += t2 - t1;
                if (changed && top.size() > 0) {
                    linesBuilt++;
                    long t3 = System.nanoTime();
                    buildLine(top);
                    buildNanos += System.nanoTime() - t3;
                    top.markSent();
                }
            }
            long c0 = System.nanoTime();
            for (int p = 0; p < PLAYERS; p++) {
                RadarSnapshot s = snapshots[p];
                if (!s.sameState(s.getName(), world, s.getX(), s.getY(), s.getZ(), s.getClanId())) {
                    throw new AssertionError("snapshot state must match itself");
                }
            }
            compareNanos += System.nanoTime() - c0;
        }
        long total = scanNanos + prepareNanos + buildNanos + compareNanos;
        System.out.printf("radar bench: %d viewers x %d players x %d passes, total %d us%n", VIEWERS, PLAYERS, PASSES,
                total / 1000);
        System.out.printf("  share scan %.1f%%  prepare %.1f%%  line-build %.1f%% (%d lines)  snapshot-compare %.1f%%%n",
                share(scanNanos, total), share(prepareNanos, total), share(buildNanos, total), linesBuilt,
                share(compareNanos, total));

        assertTrue("one simulated second took " + total + " ns", total < MicroBench.CEILING_NANOS);
        long scanAllocBytes = allocationOfScanOnly(snapshots, tops, allies, world, clans);
        assumeTrue("per-thread allocation counters unavailable", scanAllocBytes >= 0);
        assertTrue("scan and change detection allocated " + scanAllocBytes + " bytes over " + PASSES + " passes",
                scanAllocBytes < 64L * 1024);
    }

    private static double share(long part, long total) {
        return total == 0 ? 0 : 100.0 * part / total;
    }

    /** Scan plus change detection only, measured for allocation; line building is excluded on purpose. */
    private static long allocationOfScanOnly(RadarSnapshot[] snapshots, RadarTopK[] tops, RadarTopK.AllyLookup[] allies,
            UUID world, UUID[] clans) {
        ThreadMXBeanView view = ThreadMXBeanView.current();
        long start = view.allocated();
        for (int pass = 0; pass < PASSES; pass++) {
            for (int v = 0; v < VIEWERS; v++) {
                RadarSnapshot viewer = snapshots[v];
                RadarTopK top = tops[v];
                top.clear();
                for (RadarSnapshot other : snapshots) {
                    RadarTopK.consider(top, other, viewer.getPlayerId(), world, viewer.getX(), viewer.getY(),
                            viewer.getZ(), RADIUS_SQ, clans[v], allies[v], true, false);
                }
                top.prepare((pass * 17 + v) % 360 - 180);
            }
        }
        return view.allocated() < 0 || start < 0 ? -1 : view.allocated() - start;
    }

    private static void runPass(RadarSnapshot[] snapshots, RadarTopK[] tops, RadarTopK.AllyLookup[] allies,
            UUID world, UUID[] clans, int pass) {
        for (int v = 0; v < VIEWERS; v++) {
            RadarSnapshot viewer = snapshots[v];
            RadarTopK top = tops[v];
            top.clear();
            for (RadarSnapshot other : snapshots) {
                RadarTopK.consider(top, other, viewer.getPlayerId(), world, viewer.getX(), viewer.getY(),
                        viewer.getZ(), RADIUS_SQ, clans[v], allies[v], true, false);
            }
            top.prepare(pass);
        }
    }

    /** Same string shape as the live renderer, so the line-build share is representative. */
    private static String buildLine(RadarTopK top) {
        StringBuilder line = new StringBuilder(64);
        for (int i = 0; i < top.size(); i++) {
            if (i > 0) {
                line.append("  ");
            }
            line.append(RadarRules.arrow(top.arrowAt(i))).append(' ').append(top.nameAt(i)).append(' ')
                    .append(top.metersAt(i)).append('m');
        }
        return line.toString();
    }

    /** Reads the calling thread's allocated bytes, or -1 when the JVM cannot report it. */
    private static final class ThreadMXBeanView {
        private final com.sun.management.ThreadMXBean bean;
        private final long threadId = Thread.currentThread().getId();

        private ThreadMXBeanView(com.sun.management.ThreadMXBean bean) {
            this.bean = bean;
        }

        static ThreadMXBeanView current() {
            java.lang.management.ThreadMXBean raw = ManagementFactory.getThreadMXBean();
            if (!(raw instanceof com.sun.management.ThreadMXBean)) {
                return new ThreadMXBeanView(null);
            }
            com.sun.management.ThreadMXBean sun = (com.sun.management.ThreadMXBean) raw;
            if (!sun.isThreadAllocatedMemorySupported()) {
                return new ThreadMXBeanView(null);
            }
            if (!sun.isThreadAllocatedMemoryEnabled()) {
                sun.setThreadAllocatedMemoryEnabled(true);
            }
            return new ThreadMXBeanView(sun);
        }

        long allocated() {
            return bean == null ? -1L : bean.getThreadAllocatedBytes(threadId);
        }
    }
}
