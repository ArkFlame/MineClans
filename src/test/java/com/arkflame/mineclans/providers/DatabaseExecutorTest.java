package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class DatabaseExecutorTest {
    @Test
    public void shutdownDrainsAcceptedWorkAndRejectsNewWorkThroughItsFuture() {
        DatabaseExecutor executor = new DatabaseExecutor();
        AtomicInteger completed = new AtomicInteger();
        CompletableFuture<?>[] writes = new CompletableFuture<?>[16];
        try {
            for (int i = 0; i < writes.length; i++) {
                writes[i] = executor.run(completed::incrementAndGet);
            }
        } finally {
            executor.shutdown();
        }

        CompletableFuture.allOf(writes).join();
        assertEquals(writes.length, completed.get());
        assertTrue(executor.run(completed::incrementAndGet).isCompletedExceptionally());
    }

    @Test
    public void awaitIdleReturnsOnlyAfterAcceptedWorkFinishes() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            CompletableFuture<Void> gate = new CompletableFuture<>();
            AtomicInteger completed = new AtomicInteger();
            executor.run(() -> {
                gate.join();
                completed.incrementAndGet();
            });

            assertFalse("a blocked write keeps the executor busy", executor.awaitIdle(20));
            gate.complete(null);

            assertTrue(executor.awaitIdle(5_000));
            assertEquals(1, completed.get());
            assertTrue("an idle executor returns at once", executor.awaitIdle(0));
        } finally {
            executor.shutdown();
        }
    }
}
