package com.arkflame.mineclans.providers;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class DatabaseExecutor {
    private static final long SHUTDOWN_GRACE_SECONDS = 30L;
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

    public <T> CompletableFuture<T> supply(java.util.concurrent.Callable<T> callable) {
        CompletableFuture<T> result = new CompletableFuture<>();
        track(1);
        try {
            executor.execute(() -> {
                try {
                    result.complete(callable.call());
                } catch (Throwable error) {
                    result.completeExceptionally(error);
                } finally {
                    track(-1);
                }
            });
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
                executor.execute(() -> {
                    try {
                        task.run();
                        result.complete(null);
                    } catch (Throwable error) {
                        result.completeExceptionally(error);
                    } finally {
                        track(-1);
                    }
                });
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
     * Stops accepting work and lets queued writes (such as chest saves) finish. The wait is bounded so a
     * stuck database cannot hang server shutdown forever; after the grace period remaining tasks are interrupted.
     */
    public void shutdown() {
        if (shutdown.compareAndSet(false, true)) {
            executor.shutdown();
            boolean interrupted = false;
            try {
                if (!executor.awaitTermination(SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                    executor.awaitTermination(SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                executor.shutdownNow();
                interrupted = true;
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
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
