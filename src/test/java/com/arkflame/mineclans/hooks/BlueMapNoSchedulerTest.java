package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BlueMapNoSchedulerTest {
    /** Without a scheduler BlueMap never schedules: it flushes inline on the server thread and drops work elsewhere. */
    @Test
    public void withoutSchedulerBlueMapFlushesOnlyOnTheServerThread() {
        assertEquals(DynmapIntegration.FlushPlan.RUN_NOW, BlueMapIntegration.noSchedulerPlan(true));
        assertEquals(DynmapIntegration.FlushPlan.SKIP, BlueMapIntegration.noSchedulerPlan(false));
    }
}
