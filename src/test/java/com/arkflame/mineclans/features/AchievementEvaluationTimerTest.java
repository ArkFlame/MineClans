package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

public class AchievementEvaluationTimerTest {

    /** A controllable scheduler: nothing runs until the test fires a task by hand. */
    private static final class FakeScheduler implements AchievementEvaluationTimer.Delayed {
        final List<Runnable> tasks = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        final List<boolean[]> cancelled = new ArrayList<>();

        @Override
        public ScheduledTaskHandle runLater(Runnable task, long delayTicks) {
            tasks.add(task);
            delays.add(delayTicks);
            boolean[] flag = new boolean[1];
            cancelled.add(flag);
            return () -> flag[0] = true;
        }

        boolean wasCancelled(int index) {
            return cancelled.get(index)[0];
        }
    }

    @Test
    public void aScheduledRunFiresAfterTheDelayInTicks() {
        FakeScheduler scheduler = new FakeScheduler();
        AchievementEvaluationTimer timer = new AchievementEvaluationTimer(scheduler);
        AtomicInteger ran = new AtomicInteger();

        assertTrue(timer.schedule(UUID.randomUUID(), 4000L, ran::incrementAndGet));

        assertEquals("4000 ms is 80 ticks", Long.valueOf(80L), Long.valueOf(scheduler.delays.get(0)));
        assertEquals(0, ran.get());
        scheduler.tasks.get(0).run();
        assertEquals(1, ran.get());
    }

    @Test
    public void stopDropsPendingTrailingRunsAndCancelsTheirTasks() {
        FakeScheduler scheduler = new FakeScheduler();
        AchievementEvaluationTimer timer = new AchievementEvaluationTimer(scheduler);
        AtomicInteger ran = new AtomicInteger();
        timer.schedule(UUID.randomUUID(), 1000L, ran::incrementAndGet);
        timer.schedule(UUID.randomUUID(), 2000L, ran::incrementAndGet);

        timer.stop();

        assertTrue(scheduler.wasCancelled(0));
        assertTrue(scheduler.wasCancelled(1));
        // Even if a cancelled task still gets to run, it must not evaluate anything.
        scheduler.tasks.get(0).run();
        scheduler.tasks.get(1).run();
        assertEquals(0, ran.get());
    }

    @Test
    public void stopIsIdempotentAndNothingIsScheduledAfterIt() {
        FakeScheduler scheduler = new FakeScheduler();
        AchievementEvaluationTimer timer = new AchievementEvaluationTimer(scheduler);
        timer.schedule(UUID.randomUUID(), 1000L, () -> { });

        timer.stop();
        timer.stop();

        assertTrue(timer.isStopped());
        assertFalse(timer.schedule(UUID.randomUUID(), 1000L, () -> { }));
        assertEquals("no task is added after stop", 1, scheduler.tasks.size());
    }

    @Test
    public void aClanHasOneTrailingRunAtATime() {
        FakeScheduler scheduler = new FakeScheduler();
        AchievementEvaluationTimer timer = new AchievementEvaluationTimer(scheduler);
        UUID clan = UUID.randomUUID();
        AtomicInteger ran = new AtomicInteger();

        timer.schedule(clan, 1000L, ran::incrementAndGet);
        timer.schedule(clan, 3000L, ran::incrementAndGet);

        assertTrue("the earlier trailing run is replaced", scheduler.wasCancelled(0));
        scheduler.tasks.get(0).run();
        assertEquals(0, ran.get());
        scheduler.tasks.get(1).run();
        assertEquals(1, ran.get());
    }
}
