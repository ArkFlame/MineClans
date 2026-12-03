package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class ShutdownSequenceTest {

    @Test
    public void stagesRunInTheOrderTheyWereAdded() {
        List<String> ran = new ArrayList<>();
        ShutdownSequence sequence = new ShutdownSequence()
                .stage("close-chests", () -> ran.add("close-chests"))
                .stage("stop-tasks", () -> ran.add("stop-tasks"))
                .stage("flush", () -> ran.add("flush"))
                .stage("drain-executor", () -> ran.add("drain-executor"))
                .stage("close-pool", () -> ran.add("close-pool"));

        List<String> failed = sequence.run(null);

        assertEquals(Arrays.asList("close-chests", "stop-tasks", "flush", "drain-executor", "close-pool"), ran);
        assertEquals(Arrays.asList("close-chests", "stop-tasks", "flush", "drain-executor", "close-pool"),
                sequence.names());
        assertTrue(failed.isEmpty());
    }

    @Test
    public void failingStageDoesNotSkipLaterStagesAndIsReportedOnce() {
        List<String> ran = new ArrayList<>();
        List<String> reported = Collections.synchronizedList(new ArrayList<>());
        ShutdownSequence sequence = new ShutdownSequence()
                .stage("stop-tasks", () -> ran.add("stop-tasks"))
                .stage("flush", () -> {
                    ran.add("flush");
                    throw new IllegalStateException("disk full");
                })
                .stage("drain-executor", () -> ran.add("drain-executor"))
                .stage("close-pool", () -> ran.add("close-pool"));

        List<String> failed = sequence.run((stage, error) -> reported.add(stage + ":" + error.getMessage()));

        assertEquals(Arrays.asList("stop-tasks", "flush", "drain-executor", "close-pool"), ran);
        assertEquals(Collections.singletonList("flush"), failed);
        assertEquals(Collections.singletonList("flush:disk full"), reported);
    }

    @Test
    public void everyFailingStageIsReportedAndTheRestStillRun() {
        List<String> ran = new ArrayList<>();
        ShutdownSequence sequence = new ShutdownSequence()
                .stage("a", () -> {
                    throw new RuntimeException("a");
                })
                .stage("b", () -> {
                    throw new NoClassDefFoundError("b");
                })
                .stage("c", () -> ran.add("c"));

        List<String> failed = sequence.run(null);

        assertEquals(Arrays.asList("a", "b"), failed);
        assertEquals(Collections.singletonList("c"), ran);
    }

    @Test(expected = IllegalArgumentException.class)
    public void stageNeedsANameAndBody() {
        new ShutdownSequence().stage(null, () -> { });
    }
}
