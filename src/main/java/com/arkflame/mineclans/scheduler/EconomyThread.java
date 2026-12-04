package com.arkflame.mineclans.scheduler;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Runs Vault economy calls on the server thread: the primary thread on Bukkit, the global region on Folia.
 * <p>
 * Vault providers are not thread-safe, so a call made from an async continuation, an entity region or a database
 * lane must hop first. {@link #submit} returns a future that completes on the server thread. {@link #await} is the
 * synchronous form used by adapters whose callers expect a result: it runs inline when the caller already is on the
 * server thread, and otherwise waits for the hop. The wait has no timeout on purpose: a money call that is abandoned
 * may still complete later, and a retry would charge twice.
 */
public final class EconomyThread {
    private final BooleanSupplier onServerThread;
    private final Executor serverThread;

    /**
     * @param onServerThread true when the current thread is the server (global) thread
     * @param serverThread runs a task on the server (global) thread
     */
    public EconomyThread(BooleanSupplier onServerThread, Executor serverThread) {
        this.onServerThread = onServerThread;
        this.serverThread = serverThread;
    }

    /** The live plugin: the scheduler's primary thread check, and its global task queue as the hop. */
    public static EconomyThread server() {
        return new EconomyThread(() -> {
            SchedulerProvider provider = com.arkflame.mineclans.MineClans.scheduler();
            return provider == null || provider.isPrimaryThread();
        }, task -> {
            SchedulerProvider provider = com.arkflame.mineclans.MineClans.scheduler();
            if (provider == null) {
                throw new RejectedExecutionException("no scheduler to run the economy call on");
            }
            provider.runTask(task);
        });
    }

    /** Runs the work on the server thread (inline when already there). Failures complete the future exceptionally. */
    public <T> CompletableFuture<T> submit(Supplier<T> work) {
        CompletableFuture<T> future = new CompletableFuture<>();
        Runnable task = () -> {
            try {
                future.complete(work.get());
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        };
        if (onServerThread.getAsBoolean()) {
            task.run();
            return future;
        }
        try {
            serverThread.execute(task);
        } catch (RejectedExecutionException rejected) {
            future.completeExceptionally(rejected);
        }
        return future;
    }

    /**
     * Runs the work on the server thread and returns its result, or rethrows what it threw. Inline when the caller is
     * already on the server thread.
     */
    public <T> T await(Supplier<T> work) {
        if (onServerThread.getAsBoolean()) {
            return work.get();
        }
        try {
            return submit(work).get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the server thread", interrupted);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException("economy call failed", cause);
        }
    }
}
