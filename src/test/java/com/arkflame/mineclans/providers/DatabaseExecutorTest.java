package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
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
}
