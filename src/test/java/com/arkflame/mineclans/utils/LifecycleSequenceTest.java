package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class LifecycleSequenceTest {

    private static final List<String> STARTUP_ORDER = Arrays.asList(
            "config", "services-core", "database", "hooks", "services", "tasks", "listeners", "commands",
            "hooks-placeholders", "feature-sync", "hooks-economy", "self-check");

    /** Builds the startup shape used by MineClans.onEnable with fake stages that record their name. */
    private static LifecycleSequence startupShape(List<String> ran, String failingStage) {
        LifecycleSequence sequence = new LifecycleSequence();
        for (String name : STARTUP_ORDER) {
            Runnable body = () -> {
                ran.add(name);
                if (name.equals(failingStage)) {
                    throw new IllegalStateException(name + " broke");
                }
            };
            if (name.equals("config") || name.equals("database")) {
                sequence.required(name, body);
            } else {
                sequence.optional(name, body);
            }
        }
        return sequence;
    }

    @Test
    public void stagesRunInTheOrderTheyWereAddedAndTheSequenceCompletes() {
        List<String> ran = new ArrayList<>();
        LifecycleSequence.Outcome outcome = startupShape(ran, null).run(null);

        assertEquals(STARTUP_ORDER, ran);
        assertEquals(STARTUP_ORDER, startupShape(new ArrayList<>(), null).names());
        assertEquals(STARTUP_ORDER, outcome.ran());
        assertTrue(outcome.failed().isEmpty());
        assertFalse(outcome.aborted());
        assertNull(outcome.abortedAt());
    }

    @Test
    public void failingOptionalStageIsReportedAndLaterStagesStillRun() {
        List<String> ran = new ArrayList<>();
        List<String> reported = new ArrayList<>();
        LifecycleSequence.Outcome outcome = startupShape(ran, "services").run((stage, criticality, error) ->
                reported.add(stage + ":" + criticality + ":" + error.getMessage()));

        assertEquals(STARTUP_ORDER, ran);
        assertEquals(Collections.singletonList("services"), outcome.failed());
        assertEquals(Collections.singletonList("services:OPTIONAL:services broke"), reported);
        assertFalse(outcome.aborted());
    }

    @Test
    public void failingRequiredStageAbortsAndSkipsEveryLaterStage() {
        List<String> ran = new ArrayList<>();
        List<String> reported = new ArrayList<>();
        LifecycleSequence.Outcome outcome = startupShape(ran, "database").run((stage, criticality, error) ->
                reported.add(stage + ":" + criticality));

        assertEquals(Arrays.asList("config", "services-core", "database"), ran);
        assertTrue(outcome.aborted());
        assertEquals("database", outcome.abortedAt());
        assertEquals(Collections.singletonList("database"), outcome.failed());
        assertEquals(Collections.singletonList("database:REQUIRED"), reported);
    }

    @Test
    public void failingConfigStageAbortsBeforeAnyServiceStarts() {
        List<String> ran = new ArrayList<>();
        LifecycleSequence.Outcome outcome = startupShape(ran, "config").run(null);

        assertEquals(Collections.singletonList("config"), ran);
        assertEquals("config", outcome.abortedAt());
    }

    /**
     * Models the disable path: a required abort runs the shutdown stages that apply to whatever was started.
     * Stages whose resource was never created must be skipped by the teardown, and the teardown order is fixed.
     */
    @Test
    public void abortRunsOnlyTheTeardownForStartedResources() {
        List<String> started = new ArrayList<>();
        List<String> torn = new ArrayList<>();
        boolean[] databaseOpen = {false};
        boolean[] tasksRunning = {false};

        LifecycleSequence startup = new LifecycleSequence()
                .required("config", () -> started.add("config"))
                .optional("tasks", () -> {
                    tasksRunning[0] = true;
                    started.add("tasks");
                })
                .required("database", () -> {
                    started.add("database");
                    throw new IllegalStateException("no database");
                })
                .optional("listeners", () -> started.add("listeners"));

        LifecycleSequence.Outcome outcome = startup.run(null);
        assertTrue(outcome.aborted());
        assertEquals(Arrays.asList("config", "tasks", "database"), started);

        ShutdownSequence teardown = new ShutdownSequence()
                .stage("stop-tasks", () -> {
                    if (tasksRunning[0]) {
                        torn.add("stop-tasks");
                    }
                })
                .stage("close-pool", () -> {
                    if (databaseOpen[0]) {
                        torn.add("close-pool");
                    }
                });
        assertTrue(teardown.run(null).isEmpty());
        assertEquals(Collections.singletonList("stop-tasks"), torn);
    }

    @Test(expected = IllegalArgumentException.class)
    public void stageNeedsANameAndBody() {
        new LifecycleSequence().optional(null, () -> { });
    }

    @Test(expected = IllegalArgumentException.class)
    public void requiredStageNeedsABody() {
        new LifecycleSequence().required("config", null);
    }
}
