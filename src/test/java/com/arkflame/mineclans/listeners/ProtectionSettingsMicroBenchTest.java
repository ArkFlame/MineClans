package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertTrue;

import java.util.EnumSet;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/**
 * Per-call cost of reading the protection snapshot on the event path: one volatile load of the current snapshot, then
 * field reads. The listener builds a new snapshot only on reload, so this is the whole per-event read. One million calls.
 */
public class ProtectionSettingsMicroBenchTest {
    static final int CALLS = 1_000_000;
    static volatile long SINK;

    private static final ChunkProtectionListener.Settings ALL_ON = new ChunkProtectionListener.Settings() {
        @Override
        public boolean flag(String key) {
            return true;
        }

        @Override
        public ProtectionRules.Grants grants() {
            return ProtectionRules.Grants.NONE;
        }

        @Override
        public boolean enderChestInForeignClaims() {
            return false;
        }

        @Override
        public EnumSet<ProtectionRules.Capability> trustActions() {
            return EnumSet.noneOf(ProtectionRules.Capability.class);
        }
    };

    /** Stands in for the listener's {@code volatile current} field. */
    private static volatile ProtectionSettings current = new ProtectionSettings(ALL_ON);

    @Test
    public void snapshotReadPerEvent() {
        double ns = nsPerCall(i -> {
            ProtectionSettings s = current;
            return (s.protectFire ? 1 : 0) + (s.protectFarmland ? 2 : 0) + (s.enderChestInForeignClaims ? 4 : 0);
        });
        long allocated = MicroBench.allocatedBytes(i -> {
            ProtectionSettings s = current;
            return s.protectFire ? 1 : 0;
        });
        System.out.printf("PERF16 protection snapshot read: %.2f ns/call, %d B per 100k calls%n", ns, allocated);
        assertTrue("the snapshot read must not allocate: " + allocated, allocated <= 0);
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
