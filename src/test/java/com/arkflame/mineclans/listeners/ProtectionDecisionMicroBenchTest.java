package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.listeners.ProtectionRules.Action;
import com.arkflame.mineclans.listeners.ProtectionRules.Capability;
import com.arkflame.mineclans.listeners.ProtectionRules.Grants;
import com.arkflame.mineclans.listeners.ProtectionRules.Relation;
import com.arkflame.mineclans.perf.MicroBench;

/**
 * Scoped micro-benchmarks for the pure part of the protection decision (PERFORMANCE.md section 18). One component per
 * test, 1M calls each. The pure rules take plain values, so the Bukkit adapter cost is not included. The printed
 * {@code PERF18} lines feed the composition table; the assertions are allocation floors and a generous ceiling.
 */
public class ProtectionDecisionMicroBenchTest {
    static final int CALLS = 1_000_000;
    static final long CEILING_NANOS = 10_000_000_000L;
    static volatile long SINK;

    interface Op {
        long run(int i);
    }

    static double nsPerCall(Op op) {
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
        assertTrue("the calls must finish under the ceiling", elapsed < CEILING_NANOS);
        return elapsed / (double) CALLS;
    }

    @Test
    public void protectionDecisionPureRulesDoNotAllocate() {
        UUID own = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Capability capability = Capability.values()[0];
        Grants grants = Grants.builder().grant(Relation.ALLY, capability, true).build();
        Relation[] relations = Relation.values();

        double relationNs = nsPerCall(i -> ProtectionRules.relationOf(i % 3 == 0 ? null : other, own,
                relations[i % relations.length]) == Relation.OWN ? 1 : 0);
        double mayActNs = nsPerCall(i -> ProtectionRules.playerMayAct(relations[i % relations.length], i % 50 == 0,
                capability, grants) ? 1 : 0);
        double capabilityNs = nsPerCall(i -> ProtectionRules.capabilityOf(
                Action.values()[i % Action.values().length], i % 2 == 0) == null ? 0 : 1);
        double dispenserNs = nsPerCall(i -> ProtectionRules.dispenserProjectileMayFire(true,
                i % 2 == 0 ? own : null, other) ? 1 : 0);

        long allocated = MicroBench.allocatedBytes(i -> ProtectionRules.playerMayAct(relations[i % relations.length],
                false, capability, grants) ? 1 : 0);
        long relationAlloc = MicroBench.allocatedBytes(i -> ProtectionRules.relationOf(other, own,
                relations[i % relations.length]) == Relation.OWN ? 1 : 0);
        System.out.printf("PERF18 protection relationOf %.1f ns, playerMayAct+grants %.1f ns, capabilityOf %.1f ns,"
                + " dispenser %.1f ns%n", relationNs, mayActNs, capabilityNs, dispenserNs);
        System.out.printf("PERF18 protection allocation per 100k: playerMayAct %d B, relationOf %d B%n", allocated,
                relationAlloc);
        assertTrue("playerMayAct must not allocate: " + allocated, allocated <= 0);
        assertTrue("relationOf must not allocate: " + relationAlloc, relationAlloc <= 0);
    }
}
