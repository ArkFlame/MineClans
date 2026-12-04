package com.arkflame.mineclans.api;

import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;
import com.arkflame.mineclans.utils.RetryPolicy;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orders chest page saves per clan. At most one save per clan is in flight; later saves for the same clan
 * wait in FIFO order and start only after the previous one has settled, so two quick page switches persist
 * in the order they were made. Each save is retried through {@link RetryPolicy} delays, and its outcome is
 * reported exactly once through the settle callback.
 *
 * <p>A failed attempt does not sleep on the database lane. The retry is handed to {@link Lane#after}, which
 * runs it later on a timer, so the pool keeps serving other clans while this clan waits. This clan stays
 * busy during the wait, so its own saves still queue behind the retry.
 *
 * <p>The class holds no Bukkit or database types. {@link Lane} decides where a save runs and {@link Store}
 * performs the guarded write, so the ordering, retry and shutdown rules are testable with plain threads.
 */
final class ChestSaveSequencer {

    /** Where a save runs: the database pool while the server is live, the calling thread while it stops. */
    interface Lane {
        /** True while shutdown has begun; saves then run inline so they are not queued behind a stopping pool. */
        boolean shuttingDown();

        /** Queues the task on the database pool, or runs it inline when the pool refuses it. */
        CompletableFuture<Void> async(CheckedRunnable task);

        /** Runs the task on the calling thread. */
        CompletableFuture<Void> inline(CheckedRunnable task);

        /**
         * Runs the task on the retry timer once {@code delayMillis} has passed, without occupying a database
         * thread while it waits. Throws when the timer refuses the task.
         */
        void after(long delayMillis, Runnable task);
    }

    /** Performs one clan-guarded write. Returns false when the write was skipped because the clan is gone. */
    interface Store {
        boolean writeIfLive(UUID clan, CheckedRunnable write) throws Exception;
    }

    /** Final state of one submitted save. */
    enum Outcome {
        /** The page was written. */
        SAVED,
        /** The clan was disbanded, so nothing was written. */
        SKIPPED_DISBANDED,
        /** No page data was given: the caller only releases its claim. */
        RELEASE_ONLY,
        /** Every attempt failed, or the lane dropped the save. */
        FAILED
    }

    /** Called exactly once per submitted save, on the thread that settled it. */
    interface Settle {
        void settled(Outcome outcome, Throwable error);
    }

    static final int DEFAULT_ATTEMPTS = 4;
    static final long DEFAULT_BACKOFF_MILLIS = 200L;
    static final long DEFAULT_MAX_BACKOFF_MILLIS = 2000L;

    private final Lane lane;
    private final Store store;
    private final int attempts;
    private final long backoffMillis;
    private final long maxBackoffMillis;

    /** Per clan: present while a save is in flight; the queue holds the saves waiting behind it. Guarded by this. */
    private final Map<UUID, ArrayDeque<Job>> busy = new HashMap<>();

    ChestSaveSequencer(Lane lane, Store store) {
        this(lane, store, DEFAULT_ATTEMPTS, DEFAULT_BACKOFF_MILLIS, DEFAULT_MAX_BACKOFF_MILLIS);
    }

    ChestSaveSequencer(Lane lane, Store store, int attempts, long backoffMillis, long maxBackoffMillis) {
        this.lane = lane;
        this.store = store;
        this.attempts = attempts;
        this.backoffMillis = backoffMillis;
        this.maxBackoffMillis = maxBackoffMillis;
    }

    /**
     * Submits one save for a clan. {@code page} is the write to run, or null for a release-only call.
     * Returns immediately; {@code settle} runs when the save has finished or was skipped.
     */
    void submit(UUID clan, CheckedRunnable page, Settle settle) {
        Job job = new Job(clan, page, settle);
        synchronized (this) {
            ArrayDeque<Job> queue = busy.get(clan);
            if (queue != null) {
                queue.add(job);
                return;
            }
            busy.put(clan, new ArrayDeque<>());
        }
        dispatch(job);
    }

    /** True while the clan has a save in flight or queued. Used by tests. */
    synchronized boolean isBusy(UUID clan) {
        return busy.containsKey(clan);
    }

    private void dispatch(Job job) {
        CompletableFuture<Void> outcome;
        try {
            outcome = lane.shuttingDown()
                    ? lane.inline(() -> run(job))
                    : lane.async(() -> run(job));
        } catch (RuntimeException error) {
            if (job.claim()) {
                settle(job, Outcome.FAILED, error);
                finish(job.clan);
            }
            return;
        }
        outcome.whenComplete((ignored, error) -> {
            // A job the pool dropped at shutdown never ran: fail it here so the clan's queue keeps moving.
            if (error != null && job.claim()) {
                settle(job, Outcome.FAILED, error);
                finish(job.clan);
            }
        });
    }

    private void run(Job job) {
        if (job.isSettled()) {
            return;
        }
        if (job.page == null) {
            settleAndFinish(job, Outcome.RELEASE_ONLY, null);
            return;
        }
        try {
            boolean live = store.writeIfLive(job.clan, job.page);
            settleAndFinish(job, live ? Outcome.SAVED : Outcome.SKIPPED_DISBANDED, null);
        } catch (Throwable error) {
            job.failedAttempts++;
            if (job.failedAttempts < attempts) {
                retryLater(job, error);
            } else {
                settleAndFinish(job, Outcome.FAILED, error);
            }
        }
    }

    /** Hands the failed job back to the timer. The database thread that ran it returns immediately. */
    private void retryLater(Job job, Throwable error) {
        // During shutdown the timer may not fire in time, so the retry runs at once on the calling thread.
        if (lane.shuttingDown()) {
            dispatch(job);
            return;
        }
        long delay = RetryPolicy.delayMillis(job.failedAttempts, backoffMillis, maxBackoffMillis);
        try {
            lane.after(delay, () -> dispatch(job));
        } catch (RuntimeException refused) {
            if (job.claim()) {
                settle(job, Outcome.FAILED, error);
                finish(job.clan);
            }
        }
    }

    private void settleAndFinish(Job job, Outcome outcome, Throwable error) {
        if (!job.claim()) {
            return;
        }
        try {
            settle(job, outcome, error);
        } finally {
            finish(job.clan);
        }
    }

    private static void settle(Job job, Outcome outcome, Throwable error) {
        job.settle.settled(outcome, error);
    }

    /** Starts the next queued save for the clan, or marks the clan idle. */
    private void finish(UUID clan) {
        Job next;
        synchronized (this) {
            ArrayDeque<Job> queue = busy.get(clan);
            next = queue == null ? null : queue.poll();
            if (next == null) {
                busy.remove(clan);
                return;
            }
        }
        dispatch(next);
    }

    /**
     * One submitted save. {@link #claim()} makes sure it settles exactly once. {@code failedAttempts} is only
     * touched by the one thread that runs the job at a time, since a clan has at most one job in flight.
     */
    private final class Job {
        final UUID clan;
        final CheckedRunnable page;
        final Settle settle;
        int failedAttempts;
        private final AtomicBoolean claimed = new AtomicBoolean(false);

        Job(UUID clan, CheckedRunnable page, Settle settle) {
            this.clan = clan;
            this.page = page;
            this.settle = settle;
        }

        boolean isSettled() {
            return claimed.get();
        }

        boolean claim() {
            return claimed.compareAndSet(false, true);
        }
    }
}
