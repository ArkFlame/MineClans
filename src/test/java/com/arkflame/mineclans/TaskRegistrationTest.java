package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.junit.Test;

import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Characterizes the order and arguments of the periodic-task sync that MineClans runs on every enable and reload.
 * The recorder captures each start, stop and restart call; the starters are never run, so no server is needed.
 */
public class TaskRegistrationTest {

    private static final TaskRegistration.ClanEvents EVENTS = new TaskRegistration.ClanEvents() {
        @Override
        public void runTimer() {
        }

        @Override
        public void cancel() {
        }
    };

    private static final class Recorder implements TaskRegistration.Sink {
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean restartIfChanged(String name, Object fingerprint, Supplier<ScheduledTaskHandle> starter) {
            calls.add("restart:" + name + ":" + fingerprint);
            return true;
        }

        @Override
        public boolean start(String name, Supplier<ScheduledTaskHandle> starter) {
            calls.add("start:" + name);
            return true;
        }

        @Override
        public boolean stop(String name) {
            calls.add("stop:" + name);
            return true;
        }
    }

    private static final class Settings implements TaskRegistration.Settings {
        final Set<String> enabled = new HashSet<>();
        final Map<String, Integer> ints = new HashMap<>();

        Settings enable(String... features) {
            enabled.addAll(Arrays.asList(features));
            return this;
        }

        @Override
        public boolean isEnabled(String feature) {
            return enabled.contains(feature);
        }

        @Override
        public int getInt(String path, int fallback) {
            return ints.getOrDefault(path, fallback);
        }
    }

    private static List<String> sync(Settings settings, TaskRegistration.ClanEvents events) {
        Recorder recorder = new Recorder();
        TaskRegistration.sync(recorder, settings, events);
        return recorder.calls;
    }

    @Test
    public void allTogglesOffWithoutAClanEventTimerStopsTheToggledTasks() {
        assertEquals(Arrays.asList("stop:perks", "start:inactive", "stop:buffs", "stop:power", "stop:particles"),
                sync(new Settings(), null));
    }

    @Test
    public void allTogglesOnWithoutAClanEventTimerStartsTheToggledTasksInOrder() {
        assertEquals(Arrays.asList("start:perks", "start:inactive", "start:buffs", "start:power", "start:particles"),
                sync(new Settings().enable("perks", "buffs", "power", "claims"), null));
    }

    @Test
    public void inactiveTaskIsAlwaysStartedEvenWhenEverythingIsDisabled() {
        List<String> calls = sync(new Settings(), null);
        assertEquals(1, calls.stream().filter("start:inactive"::equals).count());
    }

    @Test
    public void enabledClanEventsRestartWithTheDefaultIntervalAndTimeLimitFingerprint() {
        Settings settings = new Settings().enable("events", "perks", "buffs", "power", "claims");
        List<String> calls = sync(settings, EVENTS);
        assertEquals("restart:clan-events:25|5", calls.get(0));
        assertEquals(Arrays.asList("start:perks", "start:inactive", "start:buffs", "start:power", "start:particles"),
                calls.subList(1, calls.size()));
    }

    @Test
    public void configuredEventTimingsAreReadIntoTheFingerprint() {
        Settings settings = new Settings().enable("events");
        settings.ints.put("events.interval", 10);
        settings.ints.put("events.time-limit", 2);
        assertEquals(Arrays.asList("restart:clan-events:10|2", "stop:perks", "start:inactive", "stop:buffs",
                "stop:power", "stop:particles"), sync(settings, EVENTS));
    }

    @Test
    public void disabledClanEventsStopOnlyTheEventTaskFirst() {
        assertEquals("stop:clan-events", sync(new Settings(), EVENTS).get(0));
    }
}
