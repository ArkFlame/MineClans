package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.arkflame.mineclans.providers.DatabaseExecutor;

/** Guard for the non-blocking bank variants: the caller returns at once and the blocking work runs on the lane. */
public class ClanBankOffloadTest {

    @Test
    public void workRunsOnTheDatabaseLaneNotOnTheCaller() throws Exception {
        DatabaseExecutor lane = new DatabaseExecutor();
        try {
            Thread caller = Thread.currentThread();
            CompletableFuture<Boolean> onLane = ClanBankOps.offload(lane, () -> lane.isDatabaseThread());
            assertTrue(onLane.get(5, TimeUnit.SECONDS));
            CompletableFuture<Thread> ranOn = ClanBankOps.offload(lane, Thread::currentThread);
            assertFalse("the bank call must not run on the caller", ranOn.get(5, TimeUnit.SECONDS) == caller);
        } finally {
            lane.shutdown(5_000L);
        }
    }

    /** The caller must return while the blocking work is still parked (a stand-in for a Vault call that waits). */
    @Test
    public void callerReturnsWhileTheBlockingWorkIsStillParked() throws Exception {
        DatabaseExecutor lane = new DatabaseExecutor();
        CountDownLatch parked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            CompletableFuture<String> pending = ClanBankOps.offload(lane, () -> {
                parked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return "done";
            });
            assertTrue(parked.await(5, TimeUnit.SECONDS));
            assertFalse("the future must still be pending while the work is parked", pending.isDone());
            release.countDown();
            assertEquals("done", pending.get(5, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            lane.shutdown(5_000L);
        }
    }

    /** A stopped or missing lane fails the future instead of running the blocking body on the caller. */
    @Test
    public void stoppedOrMissingLaneFailsTheFutureWithoutRunningTheWork() throws Exception {
        boolean[] ran = {false};
        CompletableFuture<Integer> missing = ClanBankOps.offload(null, () -> {
            ran[0] = true;
            return 1;
        });
        assertFailedWith(missing, IllegalStateException.class);

        DatabaseExecutor lane = new DatabaseExecutor();
        lane.shutdown(5_000L);
        CompletableFuture<Integer> stopped = ClanBankOps.offload(lane, () -> {
            ran[0] = true;
            return 2;
        });
        assertFailedWith(stopped, RejectedExecutionException.class);
        assertFalse("a refused bank call must never run on the caller", ran[0]);
    }

    private static void assertFailedWith(CompletableFuture<?> future, Class<? extends Throwable> expected)
            throws InterruptedException {
        try {
            future.get(5, TimeUnit.SECONDS);
            fail("expected the future to fail");
        } catch (ExecutionException failed) {
            assertTrue("was " + failed.getCause(), expected.isInstance(failed.getCause()));
        } catch (java.util.concurrent.TimeoutException timeout) {
            fail("the future did not complete");
        }
    }
}
