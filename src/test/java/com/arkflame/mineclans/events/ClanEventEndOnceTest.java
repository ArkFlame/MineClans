package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * Two region threads can complete the same event at once (two objectives finishing for one clan). Only one of
 * them may claim the end, otherwise the winner reward is paid twice.
 */
public class ClanEventEndOnceTest {

    private static ClanEvent activeEvent() {
        ClanEvent event = new ClanEvent(
                new EventConfig("test", "test", Collections.emptyMap(), Collections.emptyList(), 0));
        event.setActive(true);
        return event;
    }

    @Test
    public void concurrentClaimsEndTheEventExactlyOnce() throws Exception {
        for (int round = 0; round < 200; round++) {
            ClanEvent event = activeEvent();
            int threads = 8;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger claims = new AtomicInteger();
            try {
                Future<?>[] futures = new Future<?>[threads];
                for (int i = 0; i < threads; i++) {
                    futures[i] = pool.submit(() -> {
                        start.await();
                        if (event.claimEnd()) {
                            claims.incrementAndGet();
                        }
                        return null;
                    });
                }
                start.countDown();
                for (Future<?> future : futures) {
                    future.get();
                }
            } finally {
                pool.shutdownNow();
            }
            assertEquals("round " + round, 1, claims.get());
            assertFalse(event.isActive());
        }
    }

    @Test
    public void claimEndReportsFalseOnceEnded() {
        ClanEvent event = activeEvent();
        assertTrue(event.claimEnd());
        assertFalse(event.claimEnd());
        assertFalse(event.isActive());
    }
}
