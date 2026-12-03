package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.util.function.IntToLongFunction;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/**
 * Hologram placement is recomputed when a viewer changes position. Each call returns one small Point, so the
 * allocation ceiling is one object (about 32 bytes) per call, not a per-call collection or string.
 */
public class HologramPlacementMicroBenchTest {

    @Test
    public void placementIsFastAndAllocatesOnlyTheReturnedPoint() {
        IntToLongFunction place = i -> {
            HologramPlacement.Point point = HologramPlacement.compute(
                    100.5 + (i & 15), 65.62, -40.5 + (i & 7), 100 + (i & 15), -40 + (i & 7),
                    1.5, 2.0, 6.0);
            return Double.doubleToRawLongBits(point.x);
        };
        long elapsed = MicroBench.timeNanos(place);
        assertTrue("100k hologram placements took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);

        long bytes = MicroBench.allocatedBytes(place);
        assumeTrue("per-thread allocation counters unavailable", bytes >= 0);
        assertTrue("placement allocated " + bytes + " bytes over 100k calls, above 48 per call",
                bytes <= 48L * MicroBench.OPS);
    }

    @Test
    public void heightIsClampedAndHorizontalPullStaysWithinReach() {
        HologramPlacement.Point far = HologramPlacement.compute(0.0, 64.0, 0.0, 500, 500, 10.0, 2.0, 4.0);
        assertEquals(66.0, far.y, 1e-9);
        double horizontal = Math.sqrt(far.x * far.x + far.z * far.z);
        assertTrue("horizontal offset " + horizontal + " exceeds reach 4", horizontal <= 4.0 + 1e-9);
    }
}
