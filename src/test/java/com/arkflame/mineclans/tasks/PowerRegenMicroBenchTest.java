package com.arkflame.mineclans.tasks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.util.function.IntToLongFunction;

import org.junit.Test;

import com.arkflame.mineclans.perf.MicroBench;

/** Power regen formula, evaluated per cached online player each update. Must be pure arithmetic. */
public class PowerRegenMicroBenchTest {

    @Test
    public void regenFormulaMatchesTheHourlyRateAndDoublesWhenNegative() {
        // 4 power per hour over a 2-minute interval is 4 / 30 per update.
        assertEquals(4.0 / 30.0, PowerTask.regenPerUpdate(1.0, 0.0), 1e-12);
        assertEquals(8.0 / 30.0, PowerTask.regenPerUpdate(1.0, -5.0), 1e-12);
        assertEquals(4.0 / 30.0 * 1.5, PowerTask.regenPerUpdate(1.5, 10.0), 1e-12);
    }

    @Test
    public void regenFormulaIsFastAndAllocationFree() {
        IntToLongFunction regen = i -> Double.doubleToRawLongBits(
                PowerTask.regenPerUpdate(1.0 + (i & 3), (i & 1) == 0 ? -1.0 : 1.0));
        long elapsed = MicroBench.timeNanos(regen);
        assertTrue("100k regen evaluations took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);

        long bytes = MicroBench.allocatedBytes(regen);
        assumeTrue("per-thread allocation counters unavailable", bytes >= 0);
        assertTrue("regen formula allocated " + bytes + " bytes", bytes < 64L * 1024);
    }
}
