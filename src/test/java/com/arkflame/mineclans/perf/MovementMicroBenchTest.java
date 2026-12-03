package com.arkflame.mineclans.perf;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Test;

import com.arkflame.mineclans.listeners.MovementGeometry;

/** Per-move geometry: the common same-chunk path must stay allocation-free and well under the ceiling. */
public class MovementMicroBenchTest {

    @Test
    public void perMoveChunkGeometryIsFastAndAllocationFree() {
        // Walk a player across chunk borders so both the same-chunk and crossing branches run.
        IntegerToLong move = i -> MovementGeometry.changedChunk(true, i, -i, i + 1, -i) ? 1L : 0L;
        long elapsed = MicroBench.timeNanos(move::apply);
        assertTrue("100k move checks took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);

        long bytes = MicroBench.allocatedBytes(move::apply);
        assumeTrue("per-thread allocation counters unavailable", bytes >= 0);
        assertTrue("move geometry allocated " + bytes + " bytes over 100k calls", bytes < 64L * 1024);
    }

    @Test
    public void rotationAndRadiusChecksAreFastAndAllocationFree() {
        IntegerToLong check = i -> {
            double x = i * 0.01;
            boolean rotationOnly = MovementGeometry.isRotationOnly(true, x, 64, 0, x, 64, 0);
            boolean beyond = MovementGeometry.isBeyondCancelRadius(true, x * x);
            return (rotationOnly ? 1L : 0L) + (beyond ? 2L : 0L);
        };
        long elapsed = MicroBench.timeNanos(check::apply);
        assertTrue("100k rotation/radius checks took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);

        long bytes = MicroBench.allocatedBytes(check::apply);
        assumeTrue("per-thread allocation counters unavailable", bytes >= 0);
        assertTrue("rotation/radius checks allocated " + bytes + " bytes", bytes < 64L * 1024);
    }

    /** Local functional interface so the benchmark body reads as one expression. */
    private interface IntegerToLong {
        long apply(int i);
    }
}
