package com.arkflame.mineclans.providers;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class DatabaseExecutor {
    /** Default bound on the shutdown drain when no configured value is given (database.shutdown-wait-seconds). */
    public static final long DEFAULT_SHUTDOWN_WAIT_MILLIS = 10_000L;
    /** Upper bound on how long shutdown waits for interrupted threads after the drain expired. */
    private static final long TERMINATION_AFTER_INTERRUPT_MILLIS = 1_000L;
    private final ExecutorService executor;
    private final AtomicBoolean shutdown = new AtomicBoolean(false);
    /** Accepted tasks that have not finished yet; guarded by {@code idleLock}. */
    private final Object idleLock = new Object();
    private int inFlight;

    public DatabaseExecutor() {
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "MineClans-Database-" + System.nanoTime());
            t.setDaemon(false);
            return t;
        });
    }

    /**
     * One accepted unit of work. A job that is still queued when the drain expires is removed from the queue by
     * {@code shutdownNow} and never runs, so {@link #drop()} is what fails its future and releases its slot.
     */
    private final class Job implements Runnable {
        private final Runnable body;
        private final CompletableFuture<?> result;

        Job(Runnable body, CompletableFuture<?> result) {
            this.body = body;
            this.result = result;
        }

        @Override
        public void run() {
            try {
                body.run();
            } finally {
                track(-1);
            }
        }

        void drop() {
            result.completeExceptionally(new RejectedExecutionException("MineClans database task dropped at shutdown"));
            track(-1);
        }
    }

    public <T> CompletableFuture<T> supply(java.util.concurrent.Callable<T> callable) {
        CompletableFuture<T> result = new CompletableFuture<>();
        track(1);
        try {
            executor.execute(new Job(() -> {
                try {
                    result.complete(callable.call());
                } catch (Throwable error) {
                    result.completeExceptionally(error);
                }
            }, result));
        } catch (RejectedExecutionException error) {
            track(-1);
            result.completeExceptionally(error);
        }
        return result;
    }

    private void track(int delta) {
        synchronized (idleLock) {
            inFlight += delta;
            if (inFlight <= 0) idleLock.notifyAll();
        }
    }

    /**
     * Waits until every task accepted so far has finished, or until the timeout passes. Shutdown uses it to
     * order its stages: finish the writes already in flight, then start the next stage.
     *
     * @return true when the executor was idle before the timeout
     */
    public boolean awaitIdle(long timeoutMillis) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        synchronized (idleLock) {
            while (inFlight > 0) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return false;
                try {
                    TimeUnit.NANOSECONDS.timedWait(idleLock, remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return inFlight <= 0;
                }
            }
            return true;
        }
    }

    public CompletableFuture<Void> run(CheckedRunnable runnable) {
        return supply(() -> {
            runnable.run();
            return null;
        });
    }

    /**
     * Like {@link #run}, but when the pool refuses the job (it is shutting down, or the refusal races
     * with shutdown) the task runs inline on the calling thread instead of failing. Used for writes that
     * must not be lost, such as chest saves that finish while the server stops.
     */
    public CompletableFuture<Void> runOrInlineWhenRefused(CheckedRunnable task) {
        if (!shutdown.get()) {
            CompletableFuture<Void> result = new CompletableFuture<>();
            track(1);
            try {
                executor.execute(new Job(() -> {
                    try {
                        task.run();
                        result.complete(null);
                    } catch (Throwable error) {
                        result.completeExceptionally(error);
                    }
                }, result));
                return result;
            } catch (RejectedExecutionException refused) {
                track(-1);
            }
        }
        return runInline(task);
    }

    /**
     * Runs the task on the calling thread, bounded by the task's own retry policy, and reports the outcome
     * as a completed future. Never queues behind the pool.
     */
    public CompletableFuture<Void> runInline(CheckedRunnable task) {
        CompletableFuture<Void> result = new CompletableFuture<>();
        try {
            task.run();
            result.complete(null);
        } catch (Throwable error) {
            result.completeExceptionally(error);
        }
        return result;
    }

    public boolean isDatabaseThread() {
        return Thread.currentThread().getName().startsWith("MineClans-Database-");
    }

    public void runOrInline(CheckedRunnable task) {
        if (isDatabaseThread()) {
            try {
                task.run();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        } else {
            run(task);
        }
    }

    public <T> CompletableFuture<T> supplyOrInline(java.util.concurrent.Callable<T> task) {
        if (isDatabaseThread()) {
            try {
                return CompletableFuture.completedFuture(task.call());
            } catch (RuntimeException e) {
                CompletableFuture<T> failed = new CompletableFuture<>();
                failed.completeExceptionally(e);
                return failed;
            } catch (Exception e) {
                CompletableFuture<T> failed = new CompletableFuture<>();
                failed.completeExceptionally(new java.util.concurrent.CompletionException(e));
                return failed;
            }
        }
        return supply(task);
    }

    /**
     * Stops accepting work, then drains the accepted work for up to {@code waitMillis}. Calls made after this
     * point are refused (their futures fail; inline writes run on the caller). Once the wait expires, queued
     * jobs are dropped (their futures fail) and running ones are interrupted.
     *
     * <p>Callers must close the database connection pool only after this returns.
     *
     * @return the number of accepted tasks that had not finished when the wait expired (0 when drained in time)
     */
    public int shutdown(long waitMillis) {
        if (!shutdown.compareAndSet(false, true)) {
            return 0;
        }
        executor.shutdown();
        if (awaitIdle(Math.max(0L, waitMillis))) {
            awaitTerminationQuietly(TERMINATION_AFTER_INTERRUPT_MILLIS);
            return 0;
        }
        int dropped;
        synchronized (idleLock) {
            dropped = inFlight;
        }
        for (Runnable queued : executor.shutdownNow()) {
            if (queued instanceof Job) {
                ((Job) queued).drop();
            }
        }
        awaitTerminationQuietly(TERMINATION_AFTER_INTERRUPT_MILLIS);
        return dropped;
    }

    /** Drains with {@link #DEFAULT_SHUTDOWN_WAIT_MILLIS}. */
    public int shutdown() {
        return shutdown(DEFAULT_SHUTDOWN_WAIT_MILLIS);
    }

    private void awaitTerminationQuietly(long millis) {
        boolean interrupted = false;
        try {
            executor.awaitTermination(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            executor.shutdownNow();
            interrupted = true;
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    public ExecutorService getExecutor() {
        return executor;
    }

    @FunctionalInterface
    public interface CheckedRunnable {
        void run() throws Exception;
    }
}
