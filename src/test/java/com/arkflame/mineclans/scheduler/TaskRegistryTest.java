package com.arkflame.mineclans.scheduler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class TaskRegistryTest {

    /** A handle that records its own cancellation. */
    private static final class Probe implements ScheduledTaskHandle {
        final String name;
        final List<String> log;
        int cancels;

        Probe(String name, List<String> log) {
            this.name = name;
            this.log = log;
        }

        @Override
        public void cancel() {
            cancels++;
            log.add("cancel:" + name);
        }
    }

    @Test
    public void doubleStartStartsOnce() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        int[] starts = {0};
        assertTrue(registry.start("power", () -> {
            starts[0]++;
            return new Probe("power", log);
        }));
        assertFalse(registry.start("power", () -> {
            starts[0]++;
            return new Probe("power", log);
        }));
        assertEquals(1, starts[0]);
        assertEquals(1, registry.size());
        assertTrue(registry.isRunning("power"));
    }

    @Test
    public void stopCancelsOnceAndForgets() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.start("perks", () -> new Probe("perks", log));
        assertTrue(registry.stop("perks"));
        assertFalse(registry.stop("perks"));
        assertFalse(registry.isRunning("perks"));
        assertEquals(java.util.Collections.singletonList("cancel:perks"), log);
    }

    @Test
    public void stopUnknownNameIsNoOp() {
        TaskRegistry registry = new TaskRegistry();
        assertFalse(registry.stop("never-started"));
        assertEquals(0, registry.size());
    }

    @Test
    public void reloadCancelsThenRestartsExactlyOnce() {
        // Mirrors syncRuntime: a task that is disabled is stopped, then enabled again on the next reload.
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        int[] starts = {0};
        for (int reload = 0; reload < 2; reload++) {
            registry.start("particles", () -> {
                starts[0]++;
                return new Probe("particles", log);
            });
            registry.start("particles", () -> {
                starts[0]++;
                return new Probe("particles", log);
            });
            registry.stop("particles");
        }
        assertEquals(2, starts[0]);
        assertEquals(java.util.Arrays.asList("cancel:particles", "cancel:particles"), log);
        assertEquals(0, registry.size());
    }

    @Test
    public void cancelAllCancelsInStartOrderAndEmpties() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.start("perks", () -> new Probe("perks", log));
        registry.start("power", () -> new Probe("power", log));
        registry.start("buffs", () -> new Probe("buffs", log));
        registry.cancelAll();
        assertEquals(java.util.Arrays.asList("cancel:perks", "cancel:power", "cancel:buffs"), log);
        assertEquals(0, registry.size());
        registry.cancelAll();
        assertEquals(3, log.size());
    }

    @Test
    public void startAfterCancelAllStartsAgain() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.start("power", () -> new Probe("power", log));
        registry.cancelAll();
        assertTrue(registry.start("power", () -> new Probe("power", log)));
        assertTrue(registry.isRunning("power"));
    }

    @Test
    public void nullHandleCountsAsRunningNoop() {
        TaskRegistry registry = new TaskRegistry();
        assertTrue(registry.start("power", () -> null));
        assertTrue(registry.isRunning("power"));
        assertTrue(registry.stop("power"));
    }

    @Test
    public void restartIfChangedLeavesAnUnchangedTaskAlone() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.restartIfChanged("events", "5|5", () -> new Probe("events#1", log));
        assertFalse(registry.restartIfChanged("events", "5|5", () -> new Probe("events#2", log)));
        assertEquals(1, registry.size());
        assertEquals(new ArrayList<String>(), log);
    }

    @Test
    public void restartIfChangedCancelsTheOldTaskAndStartsExactlyOneNewOne() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.restartIfChanged("events", "5|5", () -> new Probe("old", log));
        assertTrue(registry.restartIfChanged("events", "10|5", () -> new Probe("new", log)));
        assertEquals(java.util.Arrays.asList("cancel:old"), log);
        assertEquals(1, registry.size());
        assertFalse(registry.restartIfChanged("events", "10|5", () -> new Probe("again", log)));
    }

    @Test
    public void restartIfChangedStartsAStoppedTaskAndPlainStartKeepsNoFingerprint() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        assertTrue(registry.restartIfChanged("events", "5|5", () -> new Probe("first", log)));
        registry.stop("events");
        assertTrue(registry.restartIfChanged("events", "5|5", () -> new Probe("second", log)));
        assertTrue(registry.start("plain", () -> new Probe("plain", log)));
        // A plain start has no fingerprint, so a restart with any fingerprint replaces it once.
        assertTrue(registry.restartIfChanged("plain", "x", () -> new Probe("plain2", log)));
        assertEquals(java.util.Arrays.asList("cancel:plain"), log.subList(log.size() - 1, log.size()));
    }

    @Test
    public void cancelAllForgetsFingerprintsSoTheNextRestartStartsOnce() {
        TaskRegistry registry = new TaskRegistry();
        List<String> log = new ArrayList<>();
        registry.restartIfChanged("events", "5|5", () -> new Probe("a", log));
        registry.cancelAll();
        assertTrue(registry.restartIfChanged("events", "5|5", () -> new Probe("b", log)));
        assertEquals(1, registry.size());
    }
}
