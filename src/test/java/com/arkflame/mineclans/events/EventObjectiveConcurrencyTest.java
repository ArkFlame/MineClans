package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.arkflame.mineclans.enums.EventObjectiveType;
import com.arkflame.mineclans.models.Faction;

/**
 * Real-thread stress for {@link EventObjective#increaseScore}. Every thread scores the same clan, so a
 * lost update (get-then-put) shows up as a total below threads * increments.
 */
public class EventObjectiveConcurrencyTest {

    private static final int THREADS = 8;
    private static final int INCREMENTS_PER_THREAD = 50_000;

    @Test
    public void concurrentIncrementsToOneClanAreNeverLost() throws Exception {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, Integer.MAX_VALUE);
        Faction clan = new Faction(UUID.randomUUID());
        runConcurrently(THREADS, () -> {
            for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                objective.increaseScore(clan, 1);
            }
        });
        assertEquals((long) THREADS * INCREMENTS_PER_THREAD, objective.getScore(clan));
    }

    @Test
    public void concurrentWeightedIncrementsKeepExactTotalPerClan() throws Exception {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, Integer.MAX_VALUE);
        Faction a = new Faction(UUID.randomUUID());
        Faction b = new Faction(UUID.randomUUID());
        runConcurrently(THREADS, () -> {
            for (int i = 0; i < INCREMENTS_PER_THREAD; i++) {
                objective.increaseScore(a, 2);
                objective.increaseScore(b, 3);
            }
        });
        assertEquals((long) THREADS * INCREMENTS_PER_THREAD * 2, objective.getScore(a));
        assertEquals((long) THREADS * INCREMENTS_PER_THREAD * 3, objective.getScore(b));
    }

    /** Starts all workers behind one gate, then waits with bounded timeouts and rethrows any worker failure. */
    private static void runConcurrently(int threads, Runnable body) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    body.run();
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            assertTrue("pool did not terminate", pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }
}
