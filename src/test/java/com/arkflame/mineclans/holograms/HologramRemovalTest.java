package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HologramRemovalTest {
    @Test
    public void removalRunsOnceEvenWhenTimerQuitAndReplacementAllAskForIt() {
        int[] removals = new int[1];
        Runnable cleanup = HologramService.once(() -> removals[0]++);
        cleanup.run();
        cleanup.run();
        cleanup.run();
        assertEquals("a hologram is removed exactly once", 1, removals[0]);
    }
}
