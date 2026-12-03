package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
        CompletableFuture<Void> gate = new CompletableFuture<>();
        try {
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
            gate.complete(null); // never leave a pool thread parked if an assertion fails above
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

    @Test
    public void drainWithinTheWaitReportsNothingDropped() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        AtomicInteger completed = new AtomicInteger();
        CompletableFuture<?>[] writes = new CompletableFuture<?>[5];
        for (int i = 0; i < writes.length; i++) {
            writes[i] = executor.run(completed::incrementAndGet);
        }

        assertEquals(0, executor.shutdown(5_000));
        CompletableFuture.allOf(writes).get(5, TimeUnit.SECONDS);
        assertEquals(writes.length, completed.get());
    }

    @Test
    public void expiredDrainDropsQueuedAndRunningTasksAndFailsTheirFutures() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        // Pool has two threads: block both so the next jobs stay queued.
        CountDownLatch bothStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger ran = new AtomicInteger();
        CompletableFuture<?>[] blocked = new CompletableFuture<?>[2];
        for (int i = 0; i < blocked.length; i++) {
            blocked[i] = executor.run(() -> {
                bothStarted.countDown();
                release.await();
                ran.incrementAndGet();
            });
        }
        assertTrue(bothStarted.await(5, TimeUnit.SECONDS));
        CompletableFuture<?>[] queued = new CompletableFuture<?>[3];
        for (int i = 0; i < queued.length; i++) {
            queued[i] = executor.run(ran::incrementAndGet);
        }

        try {
            assertEquals("two running plus three queued", 5, executor.shutdown(20));
            for (CompletableFuture<?> future : queued) {
                assertTrue("a dropped queued task must fail its future", future.isCompletedExceptionally());
            }
        } finally {
            release.countDown();
        }
        // Interrupted running tasks finish without doing their work; queued ones never start.
        for (CompletableFuture<?> future : blocked) {
            future.handle((ok, error) -> null).get(5, TimeUnit.SECONDS);
        }
        assertEquals("no task ran its body after the drain expired", 0, ran.get());
    }

    @Test
    public void refusedWritesAfterDrainRunInlineOnCaller() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        assertEquals(0, executor.shutdown(1_000));
        CompletableFuture<Void> late = executor.runOrInlineWhenRefused(() -> { });
        assertFalse(late.isCompletedExceptionally());
        assertTrue(late.isDone());
    }
}
