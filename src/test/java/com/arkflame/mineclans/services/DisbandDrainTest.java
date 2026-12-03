package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The disband wait must not occupy the database thread, the delete must run on the database executor after the drain,
 * and shutdown must still delete synchronously.
 */
public class DisbandDrainTest {

    private static final long WAIT_MILLIS = TimeUnit.SECONDS.toMillis(5);

    private DisbandTombstones tombstones;
    private ExecutorService waiters;
    private ExecutorService databaseThread;
    private List<String> warnings;

    @Before
    public void setUp() {
        tombstones = new DisbandTombstones();
        waiters = Executors.newCachedThreadPool();
        databaseThread = Executors.newSingleThreadExecutor(named("test-database"));
        warnings = Collections.synchronizedList(new ArrayList<String>());
    }

    @After
    public void tearDown() {
        waiters.shutdownNow();
        databaseThread.shutdownNow();
    }

    private DisbandDrain drain(boolean shuttingDown, long timeoutMillis) {
        return new DisbandDrain(() -> shuttingDown, timeoutMillis, warnings::add, waiters);
    }

    /**
     * While a write is in flight the wait runs on a waiter thread: the single database thread stays free to run other
     * work, and the delete runs on that thread only after the write has closed.
     */
    @Test
    public void waitDoesNotOccupyTheDatabaseThreadAndDeleteFollowsTheDrain() throws Exception {
        UUID clan = UUID.randomUUID();
        DisbandTombstones.WriteTicket inFlight = tombstones.begin(clan);
        tombstones.mark(clan);
        AtomicBoolean writerReleased = new AtomicBoolean();
        AtomicBoolean deleteSawRelease = new AtomicBoolean();
        AtomicReference<String> deleteThread = new AtomicReference<>();

        CompletableFuture<String> deleted = drain(false, WAIT_MILLIS).thenDelete(tombstones, clan, databaseThread, () -> {
            deleteThread.set(Thread.currentThread().getName());
            deleteSawRelease.set(writerReleased.get());
            return "deleted";
        });

        CountDownLatch databaseFree = new CountDownLatch(1);
        databaseThread.execute(databaseFree::countDown);
        assertTrue("the database thread must run other work while the clan drains",
                databaseFree.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertFalse(deleted.isDone());

        writerReleased.set(true);
        inFlight.close();

        assertEquals("deleted", deleted.get(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertTrue(deleteSawRelease.get());
        assertEquals("test-database", deleteThread.get());
        assertTrue(warnings.isEmpty());
    }

    /** Shutdown path: the wait and the delete run synchronously on the calling thread. */
    @Test
    public void deleteNowWaitsAndDeletesOnTheCallingThread() throws Exception {
        UUID clan = UUID.randomUUID();
        DisbandTombstones.WriteTicket inFlight = tombstones.begin(clan);
        tombstones.mark(clan);
        AtomicBoolean writerReleased = new AtomicBoolean();
        AtomicBoolean deleteSawRelease = new AtomicBoolean();
        AtomicReference<Thread> deleteThread = new AtomicReference<>();
        AtomicReference<String> result = new AtomicReference<>();
        Thread caller = new Thread(() -> result.set(drain(true, WAIT_MILLIS).deleteNow(tombstones, clan, () -> {
            deleteThread.set(Thread.currentThread());
            deleteSawRelease.set(writerReleased.get());
            return "inline";
        })));

        caller.start();
        writerReleased.set(true);
        inFlight.close();
        caller.join(WAIT_MILLIS);

        assertFalse(caller.isAlive());
        assertEquals("inline", result.get());
        assertTrue(deleteSawRelease.get());
        assertSame(caller, deleteThread.get());
    }

    /** Shutdown with no writers in flight: the delete completes before thenDelete returns. */
    @Test
    public void shuttingDownRunsTheDeleteBeforeReturning() throws Exception {
        UUID clan = UUID.randomUUID();
        AtomicReference<Thread> deleteThread = new AtomicReference<>();

        CompletableFuture<Thread> deleted = drain(true, WAIT_MILLIS).thenDelete(tombstones, clan, databaseThread,
                () -> {
                    deleteThread.set(Thread.currentThread());
                    return Thread.currentThread();
                });

        assertTrue(deleted.isDone());
        assertSame(Thread.currentThread(), deleted.get());
        assertSame(Thread.currentThread(), deleteThread.get());
    }

    /** A database executor that refuses work (it is stopping) must not lose the delete. */
    @Test
    public void refusedDatabaseHandOffStillRunsTheDelete() throws Exception {
        UUID clan = UUID.randomUUID();
        databaseThread.shutdown();

        CompletableFuture<String> deleted = drain(false, WAIT_MILLIS).thenDelete(tombstones, clan, databaseThread,
                () -> "delivered");

        assertEquals("delivered", deleted.get(WAIT_MILLIS, TimeUnit.MILLISECONDS));
    }

    /** A writer that outlives the timeout does not hold the disband: the delete runs and one warning is logged. */
    @Test
    public void timeoutProceedsWithOneWarning() throws Exception {
        UUID clan = UUID.randomUUID();
        DisbandTombstones.WriteTicket stuck = tombstones.begin(clan);
        tombstones.mark(clan);

        CompletableFuture<String> deleted = drain(false, 1L).thenDelete(tombstones, clan, databaseThread,
                () -> "proceeded");

        assertEquals("proceeded", deleted.get(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        assertEquals(1, warnings.size());
        stuck.close();
    }

    private static ThreadFactory named(String name) {
        return task -> new Thread(task, name);
    }
}
