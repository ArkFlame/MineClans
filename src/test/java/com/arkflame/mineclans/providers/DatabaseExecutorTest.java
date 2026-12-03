package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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

    @Test
    public void refusedJobFallsBackToInlineWriteOnTheCallingThread() {
        DatabaseExecutor executor = new DatabaseExecutor();
        executor.shutdown();

        AtomicReference<Thread> ranOn = new AtomicReference<>();
        CompletableFuture<Void> outcome = executor.runOrInlineWhenRefused(() -> ranOn.set(Thread.currentThread()));

        assertTrue(outcome.isDone());
        assertFalse(outcome.isCompletedExceptionally());
        assertSame(Thread.currentThread(), ranOn.get());
    }

    @Test
    public void inlineFallbackReportsFailureInsteadOfSwallowingIt() {
        DatabaseExecutor executor = new DatabaseExecutor();
        executor.shutdown();

        CompletableFuture<Void> outcome = executor.runOrInlineWhenRefused(() -> {
            throw new IllegalStateException("disk full");
        });

        assertTrue(outcome.isCompletedExceptionally());
    }

    @Test
    public void acceptedJobStillRunsOnThePoolWhileRunning() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            AtomicReference<Boolean> onDatabaseThread = new AtomicReference<>();
            executor.runOrInlineWhenRefused(() -> onDatabaseThread.set(executor.isDatabaseThread())).get();
            assertTrue(onDatabaseThread.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void runInlineNeverQueuesBehindThePool() {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            AtomicReference<Thread> ranOn = new AtomicReference<>();
            CompletableFuture<Void> outcome = executor.runInline(() -> ranOn.set(Thread.currentThread()));
            assertTrue(outcome.isDone());
            assertSame(Thread.currentThread(), ranOn.get());
        } finally {
            executor.shutdown();
        }
    }
}
