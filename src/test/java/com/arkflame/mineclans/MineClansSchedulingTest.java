package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * With no plugin instance running (unit tests), every dispatch helper is a null-safe no-op that never invokes work.
 */
public class MineClansSchedulingTest {

    @Test
    public void nullTasksAreIgnoredWithoutAnInstance() {
        MineClans.runForEntity(null, null);
        MineClans.runForEntityLater(null, null, 10L);
        MineClans.runForLocation(null, null);
        MineClans.runSync(null);
        MineClans.runAsync(null);
        MineClans.runAsync(null, 5L);
    }

    @Test
    public void tasksAreNotRunWithoutAnInstance() {
        AtomicInteger ran = new AtomicInteger();
        MineClans.runForLocation(null, ran::incrementAndGet);
        MineClans.runAsync(ran::incrementAndGet);
        assertEquals(0, ran.get());
    }

    @Test
    public void teleportWithoutAnInstanceCompletesFalse() {
        assertFalse(MineClans.teleport(null, null).join());
    }

    @Test
    public void databaseHopWithoutAnInstanceNeverRunsWork() {
        AtomicInteger ran = new AtomicInteger();
        MineClans.runDatabaseThenForEntity(null, () -> ran.incrementAndGet(), value -> ran.incrementAndGet());
        assertEquals(0, ran.get());
    }

    @Test
    public void foliaIsOffWithoutAnInstance() {
        assertFalse(MineClans.isFolia());
    }
}
