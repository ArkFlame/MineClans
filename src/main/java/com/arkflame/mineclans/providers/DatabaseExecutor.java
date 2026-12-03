package com.arkflame.mineclans.providers;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class DatabaseExecutor {
    private final ExecutorService executor;
    private final AtomicBoolean shutdown = new AtomicBoolean(false);

    public DatabaseExecutor() {
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "MineClans-Database-" + System.nanoTime());
            t.setDaemon(false);
            return t;
        });
    }

    public <T> CompletableFuture<T> supply(java.util.concurrent.Callable<T> callable) {
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    result.complete(callable.call());
                } catch (Throwable error) {
                    result.completeExceptionally(error);
                }
            });
        } catch (RejectedExecutionException error) {
            result.completeExceptionally(error);
        }
        return result;
    }

    public CompletableFuture<Void> run(CheckedRunnable runnable) {
        return supply(() -> {
            runnable.run();
            return null;
        });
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

    public void shutdown() {
        if (shutdown.compareAndSet(false, true)) {
            executor.shutdown();
            boolean interrupted = false;
            while (!executor.isTerminated()) {
                try {
                    executor.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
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
