package com.arkflame.mineclans.services;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Runs a clan delete after the clan's in-flight writers have drained, without parking a database thread on the wait.
 *
 * <p>The wait ({@link DisbandTombstones#awaitWriters}) blocks, so it runs on a dedicated daemon pool. Only when the
 * wait is over is the delete queued on the database executor, through a {@link CompletableFuture}. A drained clan
 * therefore never holds one of the (few) database threads while a slow chest or claim write finishes.
 *
 * <p>Shutdown: when the plugin is disabling, or the database executor no longer accepts work, the wait and the
 * delete both run synchronously on the calling thread. The delete is never dropped because a pool refused it.
 */
public final class DisbandDrain {
    private final BooleanSupplier shuttingDown;
    private final long timeoutMillis;
    private final Consumer<String> warnings;
    private final ExecutorService waiters;

    /**
     * @param shuttingDown true once the plugin is disabling or the database executor has stopped accepting work
     * @param timeoutMillis upper bound on the wait for in-flight writers; the delete runs when it expires
     * @param warnings receives one message when the wait times out and the delete proceeds anyway
     */
    public DisbandDrain(BooleanSupplier shuttingDown, long timeoutMillis, Consumer<String> warnings) {
        this(shuttingDown, timeoutMillis, warnings, daemonWaiters());
    }

    DisbandDrain(BooleanSupplier shuttingDown, long timeoutMillis, Consumer<String> warnings,
            ExecutorService waiters) {
        this.shuttingDown = shuttingDown;
        this.timeoutMillis = timeoutMillis;
        this.warnings = warnings;
        this.waiters = waiters;
    }

    private static ExecutorService daemonWaiters() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task, "MineClans-DisbandDrain-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Waits for the clan's in-flight writers on a dedicated waiter thread, then runs {@code delete} on
     * {@code deleteExecutor}. The returned future completes with the delete's result, or fails with its exception.
     */
    public <T> CompletableFuture<T> thenDelete(DisbandTombstones tombstones, UUID clanId, Executor deleteExecutor,
            Supplier<T> delete) {
        if (shuttingDown.getAsBoolean()) {
            return runNow(tombstones, clanId, delete);
        }
        CompletableFuture<Void> drained;
        try {
            drained = CompletableFuture.runAsync(() -> awaitWriters(tombstones, clanId), waiters);
        } catch (RejectedExecutionException refused) {
            return runNow(tombstones, clanId, delete);
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        drained.whenComplete((ignored, error) -> queueDelete(deleteExecutor, result, delete));
        return result;
    }

    /** Waits for the clan's in-flight writers on the calling thread (bounded), then deletes synchronously. */
    public <T> T deleteNow(DisbandTombstones tombstones, UUID clanId, Supplier<T> delete) {
        awaitWriters(tombstones, clanId);
        return delete.get();
    }

    private <T> CompletableFuture<T> runNow(DisbandTombstones tombstones, UUID clanId, Supplier<T> delete) {
        CompletableFuture<T> result = new CompletableFuture<>();
        complete(result, () -> deleteNow(tombstones, clanId, delete));
        return result;
    }

    private void awaitWriters(DisbandTombstones tombstones, UUID clanId) {
        if (!tombstones.awaitWriters(clanId, timeoutMillis)) {
            warnings.accept("Disband of " + clanId + " proceeded while a clan write was still in flight");
        }
    }

    private static <T> void queueDelete(Executor executor, CompletableFuture<T> result, Supplier<T> delete) {
        try {
            executor.execute(() -> complete(result, delete));
        } catch (RejectedExecutionException refused) {
            // The executor stopped accepting work between the drain and the hand-off: the delete still runs here.
            complete(result, delete);
        }
    }

    private static <T> void complete(CompletableFuture<T> result, Supplier<T> work) {
        try {
            result.complete(work.get());
        } catch (Throwable error) {
            result.completeExceptionally(error);
        }
    }
}
