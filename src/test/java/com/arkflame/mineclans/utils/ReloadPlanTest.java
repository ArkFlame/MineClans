package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class ReloadPlanTest {

    /** One recording body per stage, in a map the plan accepts. */
    private static Map<String, Runnable> recording(List<String> log) {
        Map<String, Runnable> bodies = new HashMap<>();
        for (String stage : ReloadPlan.STAGES) {
            bodies.put(stage, () -> log.add(stage));
        }
        return bodies;
    }

    @Test
    public void stagesRunInTheDocumentedOrderAndConfigComesFirst() {
        List<String> log = new ArrayList<>();
        LifecycleSequence.Outcome outcome = ReloadPlan.build(recording(log)).run(null);
        assertEquals(ReloadPlan.STAGES, log);
        assertEquals(ReloadPlan.CONFIG, ReloadPlan.STAGES.get(0));
        assertEquals(ReloadPlan.TASKS, ReloadPlan.STAGES.get(ReloadPlan.STAGES.size() - 1));
        assertEquals(ReloadPlan.STAGES, outcome.ran());
        assertFalse(outcome.aborted());
    }

    @Test
    public void aFailingConfigStageAbortsBeforeAnyCatalogOrTaskRuns() {
        List<String> log = new ArrayList<>();
        Map<String, Runnable> bodies = recording(log);
        bodies.put(ReloadPlan.CONFIG, () -> {
            log.add(ReloadPlan.CONFIG);
            throw new IllegalStateException("bad yaml");
        });
        List<String> reported = new ArrayList<>();
        LifecycleSequence.Outcome outcome = ReloadPlan.build(bodies).run((stage, criticality, error) -> {
            reported.add(stage + ":" + criticality);
        });
        assertTrue(outcome.aborted());
        assertEquals(ReloadPlan.CONFIG, outcome.abortedAt());
        assertEquals(Collections.singletonList(ReloadPlan.CONFIG), log);
        assertEquals(Collections.singletonList(ReloadPlan.CONFIG + ":" + LifecycleSequence.Criticality.REQUIRED),
                reported);
    }

    @Test
    public void aFailingOptionalStageIsIsolatedAndTheRestStillRun() {
        List<String> log = new ArrayList<>();
        Map<String, Runnable> bodies = recording(log);
        bodies.put(ReloadPlan.PRESENTATION, () -> {
            log.add(ReloadPlan.PRESENTATION);
            throw new IllegalStateException("hologram broke");
        });
        LifecycleSequence.Outcome outcome = ReloadPlan.build(bodies).run(null);
        assertFalse(outcome.aborted());
        assertNull(outcome.abortedAt());
        assertEquals(Collections.singletonList(ReloadPlan.PRESENTATION), outcome.failed());
        assertEquals(ReloadPlan.STAGES, log);
    }

    @Test
    public void aMissingBodyIsRejectedInsteadOfSkipped() {
        Map<String, Runnable> bodies = recording(new ArrayList<>());
        bodies.remove(ReloadPlan.FEATURES);
        try {
            ReloadPlan.build(bodies);
            throw new AssertionError("a missing stage body must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains(ReloadPlan.FEATURES));
        }
    }

    @Test
    public void anUnknownStageNameIsRejected() {
        Map<String, Runnable> bodies = recording(new ArrayList<>());
        bodies.put("hooks-refresh", () -> { });
        try {
            ReloadPlan.build(bodies);
            throw new AssertionError("an unknown stage must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("hooks-refresh"));
        }
    }
}
