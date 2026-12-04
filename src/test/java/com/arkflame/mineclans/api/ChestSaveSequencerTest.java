package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;
import com.arkflame.mineclans.services.DisbandTombstones;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class ChestSaveSequencerTest {
    private static final long WAIT_SECONDS = 5L;

    private ExecutorService pool;
    private FakeLane lane;
    private final UUID clan = UUID.randomUUID();

    @Before
    public void setUp() {
        pool = Executors.newFixedThreadPool(2);
        lane = new FakeLane(pool);
    }

    @After
    public void tearDown() {
        pool.shutdownNow();
    }

    private ChestSaveSequencer sequencer(ChestSaveSequencer.Store store) {
        return new ChestSaveSequencer(lane, store, 4, 200L, 2000L);
    }

    /** Store that never skips: runs the write (which includes the retry loop) directly. */
    private static final ChestSaveSequencer.Store LIVE = (id, write) -> {
        write.run();
        return true;
    };

    @Test
    public void twoQuickPageSwitchesPersistInOrderWithoutOverlap() throws Exception {
        ChestSaveSequencer sequencer = sequencer(LIVE);
        List<String> persisted = new CopyOnWriteArrayList<>();
        AtomicInteger inWrite = new AtomicInteger();
        AtomicInteger overlaps = new AtomicInteger();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch settled = new CountDownLatch(2);
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, () -> {
            overlaps.addAndGet(inWrite.getAndIncrement());
            firstStarted.countDown();
            if (!releaseFirst.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("test never released the first save");
            }
            persisted.add("page-0");
            inWrite.decrementAndGet();
        }, (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });
        assertTrue(firstStarted.await(WAIT_SECONDS, TimeUnit.SECONDS));

        sequencer.submit(clan, () -> {
            overlaps.addAndGet(inWrite.getAndIncrement());
            persisted.add("page-1");
            inWrite.decrementAndGet();
        }, (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });
        assertTrue(sequencer.isBusy(clan));
        releaseFirst.countDown();

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(Arrays.asList("page-0", "page-1"), persisted);
        assertEquals(0, overlaps.get());
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.SAVED, ChestSaveSequencer.Outcome.SAVED), outcomes);
        awaitIdle(sequencer);
    }

    @Test
    public void failedSaveRetriesFourTimesThenReportsOnce() throws Exception {
        ChestSaveSequencer sequencer = sequencer(LIVE);
        AtomicInteger writes = new AtomicInteger();
        CountDownLatch settled = new CountDownLatch(1);
        List<Object> reports = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, () -> {
            writes.incrementAndGet();
            throw new IOException("db down");
        }, (outcome, error) -> {
            reports.add(outcome);
            reports.add(error);
            settled.countDown();
        });

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(4, writes.get());
        assertEquals(Arrays.asList(200L, 400L, 800L), lane.delays);
        assertEquals(2, reports.size());
        assertSame(ChestSaveSequencer.Outcome.FAILED, reports.get(0));
        assertTrue(reports.get(1) instanceof IOException);
        awaitIdle(sequencer);
    }

    @Test
    public void transientFailureRecoversWithinRetryBudget() throws Exception {
        ChestSaveSequencer sequencer = sequencer(LIVE);
        AtomicInteger writes = new AtomicInteger();
        CountDownLatch settled = new CountDownLatch(1);
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());

        // Assertions on the callback thread would be swallowed, so the callback only records what it saw.
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        sequencer.submit(clan, () -> {
            if (writes.incrementAndGet() < 2) throw new IOException("busy");
        }, (outcome, error) -> {
            outcomes.add(outcome);
            errors.add(error);
            settled.countDown();
        });

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        awaitIdle(sequencer);
        assertEquals(2, writes.get());
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.SAVED), outcomes);
        assertEquals(Arrays.asList((Throwable) null), errors);
    }

    @Test
    public void closeWhileSaveInFlightKeepsEveryItem() throws Exception {
        ChestSaveSequencer sequencer = sequencer(LIVE);
        List<String> persisted = new CopyOnWriteArrayList<>();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch settled = new CountDownLatch(2);
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());

        // The first page save is slow; the inventory is closed while it is still being written.
        sequencer.submit(clan, () -> {
            firstStarted.countDown();
            if (!releaseFirst.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("test never released the first save");
            }
            persisted.add("edit-before-close");
        }, (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });
        assertTrue(firstStarted.await(WAIT_SECONDS, TimeUnit.SECONDS));

        // The close path submits the final snapshot. It must queue behind the in-flight save, not drop it.
        sequencer.submit(clan, () -> persisted.add("snapshot-at-close"), (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });
        releaseFirst.countDown();

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(Arrays.asList("edit-before-close", "snapshot-at-close"), persisted);
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.SAVED, ChestSaveSequencer.Outcome.SAVED), outcomes);
        awaitIdle(sequencer);
    }

    @Test
    public void disbandedClanSkipsTheWriteAndReportsSkippedWithoutError() throws Exception {
        DisbandTombstones tombstones = new DisbandTombstones();
        tombstones.mark(clan);
        ChestSaveSequencer.Store guarded = (id, write) -> tombstones.writeIfLive(id, () -> {
            try {
                write.run();
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        });
        ChestSaveSequencer sequencer = sequencer(guarded);
        AtomicInteger writes = new AtomicInteger();
        CountDownLatch settled = new CountDownLatch(1);
        List<Object> reports = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, writes::incrementAndGet, (outcome, error) -> {
            reports.add(outcome);
            reports.add(error);
            settled.countDown();
        });

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(0, writes.get());
        assertEquals(ChestSaveSequencer.Outcome.SKIPPED_DISBANDED, reports.get(0));
        assertEquals(null, reports.get(1));
        awaitIdle(sequencer);
    }

    @Test
    public void releaseOnlyCallSettlesWithoutTouchingTheStore() throws Exception {
        AtomicInteger storeCalls = new AtomicInteger();
        ChestSaveSequencer sequencer = sequencer((id, write) -> {
            storeCalls.incrementAndGet();
            return true;
        });
        CountDownLatch settled = new CountDownLatch(1);
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, null, (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(0, storeCalls.get());
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.RELEASE_ONLY), outcomes);
    }

    @Test
    public void shutdownSavesInlineOnTheCallingThread() throws Exception {
        lane.shuttingDown.set(true);
        ChestSaveSequencer sequencer = sequencer(LIVE);
        List<Thread> writerThreads = Collections.synchronizedList(new ArrayList<>());
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, () -> writerThreads.add(Thread.currentThread()), (outcome, error) -> outcomes.add(outcome));

        assertEquals(0, lane.asyncCalls.get());
        assertEquals(1, lane.inlineCalls.get());
        assertSame(Thread.currentThread(), writerThreads.get(0));
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.SAVED), outcomes);
    }

    @Test
    public void saveDroppedByThePoolFailsOnceAndTheQueueKeepsMoving() throws Exception {
        lane.dropNextAsync.set(true);
        ChestSaveSequencer sequencer = sequencer(LIVE);
        List<String> persisted = new CopyOnWriteArrayList<>();
        List<ChestSaveSequencer.Outcome> outcomes = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch settled = new CountDownLatch(2);

        sequencer.submit(clan, () -> persisted.add("dropped"), (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });
        sequencer.submit(clan, () -> persisted.add("kept"), (outcome, error) -> {
            outcomes.add(outcome);
            settled.countDown();
        });

        assertTrue(settled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.FAILED, ChestSaveSequencer.Outcome.SAVED), outcomes);
        assertEquals(Arrays.asList("kept"), persisted);
        awaitIdle(sequencer);
    }

    @Test
    public void failingPageRetriesOnTheTimerAndDoesNotHoldAnotherClanBack() throws Exception {
        lane.holdTimers.set(true);
        ChestSaveSequencer sequencer = sequencer(LIVE);
        UUID other = UUID.randomUUID();
        AtomicInteger failingWrites = new AtomicInteger();
        CountDownLatch failingSettled = new CountDownLatch(1);
        CountDownLatch otherSaved = new CountDownLatch(1);
        List<String> persisted = new CopyOnWriteArrayList<>();
        List<ChestSaveSequencer.Outcome> failingOutcomes = Collections.synchronizedList(new ArrayList<>());

        sequencer.submit(clan, () -> {
            failingWrites.incrementAndGet();
            throw new IOException("db down");
        }, (outcome, error) -> {
            failingOutcomes.add(outcome);
            failingSettled.countDown();
        });

        // The first attempt failed and its retry is parked on the timer, not sleeping on the database lane.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (lane.parked() == 0 && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertEquals(1, lane.parked());

        sequencer.submit(other, () -> persisted.add("other-clan"), (outcome, error) -> {
            if (outcome == ChestSaveSequencer.Outcome.SAVED) {
                otherSaved.countDown();
            }
        });
        assertTrue(otherSaved.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(Arrays.asList("other-clan"), persisted);
        assertEquals(1, failingWrites.get());

        lane.releaseParked();
        assertTrue(failingSettled.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(4, failingWrites.get());
        assertEquals(Arrays.asList(ChestSaveSequencer.Outcome.FAILED), failingOutcomes);
        assertEquals(Arrays.asList(200L, 400L, 800L), lane.delays);
        awaitIdle(sequencer);
    }

    private void awaitIdle(ChestSaveSequencer sequencer) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (sequencer.isBusy(clan) && System.nanoTime() < deadline) {
            Thread.yield();
        }
        assertFalse(sequencer.isBusy(clan));
    }

    /** Lane that runs async work on a real pool, or inline, and counts which path was taken. */
    private static final class FakeLane implements ChestSaveSequencer.Lane {
        final ExecutorService pool;
        final AtomicBoolean shuttingDown = new AtomicBoolean(false);
        final AtomicBoolean dropNextAsync = new AtomicBoolean(false);
        final AtomicInteger asyncCalls = new AtomicInteger();
        final AtomicInteger inlineCalls = new AtomicInteger();
        final List<Long> delays = Collections.synchronizedList(new ArrayList<>());
        final AtomicBoolean holdTimers = new AtomicBoolean(false);
        private final List<Runnable> parked = Collections.synchronizedList(new ArrayList<>());

        FakeLane(ExecutorService pool) {
            this.pool = pool;
        }

        @Override
        public void after(long delayMillis, Runnable task) {
            delays.add(delayMillis);
            if (holdTimers.get()) {
                parked.add(task);
            } else {
                pool.execute(task);
            }
        }

        int parked() {
            return parked.size();
        }

        /** Stops holding timers and fires every parked retry now, on the calling thread. */
        void releaseParked() {
            List<Runnable> due;
            synchronized (parked) {
                due = new ArrayList<>(parked);
                parked.clear();
            }
            holdTimers.set(false);
            due.forEach(Runnable::run);
        }

        @Override
        public boolean shuttingDown() {
            return shuttingDown.get();
        }

        @Override
        public CompletableFuture<Void> async(CheckedRunnable task) {
            asyncCalls.incrementAndGet();
            CompletableFuture<Void> future = new CompletableFuture<>();
            if (dropNextAsync.compareAndSet(true, false)) {
                // Mirrors DatabaseExecutor.Job.drop(): the task never runs and its future fails.
                future.completeExceptionally(new IllegalStateException("dropped at shutdown"));
                return future;
            }
            pool.execute(() -> run(task, future));
            return future;
        }

        @Override
        public CompletableFuture<Void> inline(CheckedRunnable task) {
            inlineCalls.incrementAndGet();
            CompletableFuture<Void> future = new CompletableFuture<>();
            run(task, future);
            return future;
        }

        private static void run(CheckedRunnable task, CompletableFuture<Void> future) {
            try {
                task.run();
                future.complete(null);
            } catch (Throwable error) {
                future.completeExceptionally(error);
            }
        }
    }
}
