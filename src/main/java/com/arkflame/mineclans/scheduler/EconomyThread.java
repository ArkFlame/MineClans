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

    /**
     * Non-blocking form for callers on a region, entity or main thread: returns at once. The work runs on the server
     * thread (inline when the caller already is there) and the future completes there, so a continuation must hop
     * back to its own region before touching players or inventories. Failures complete the future exceptionally.
     */
    public <T> CompletableFuture<T> call(Supplier<T> work) {
        return submit(work);
    }

    /**
     * Same as {@link #call}; kept for existing callers. Runs the work on the server thread (inline when already there).
     * <p>
     * Outcomes, for money calls that must be classified:
     * <ul>
     * <li>Returns the work's value. A value means the work ran to completion.</li>
     * <li>Completes exceptionally with the exception the work threw. The work ran, so the effect is uncertain.</li>
     * <li>Completes exceptionally with {@link RejectedExecutionException} when the hop was refused (no scheduler, or the
     * server queue rejected the task). The work never ran, so no effect happened.</li>
     * </ul>
     */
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
     * <p>
     * Blocking: only for callers on an async or database thread. A region or entity thread must use {@link #call}
     * and chain its continuation, because the global thread may itself be waiting on that region.
     * <p>
     * Outcomes: returns the work's value; rethrows what the work threw (the work ran, so the effect is uncertain);
     * throws {@link RejectedExecutionException} when the hop was refused (the work never ran); throws
     * {@link IllegalStateException} when the wait is interrupted (the work may still run later, so it is uncertain).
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
