package com.arkflame.mineclans.utils;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Serializes asynchronous steps per key. Each call to {@link #submit} starts only after the
 * previously submitted step for the same key has finished, while different keys run freely.
 * This keeps two quick writes for the same clan (or clan pair) from reaching the database out of order.
 *
 * <p>A failed step does not block the lane: the next step still runs, and the caller of the failed
 * step receives the exception through its own future.
 */
public final class OrderedLanes<K> {
    /** Tail of each lane: completes (normally) once the most recent step for that key has finished. */
    private final Map<K, CompletableFuture<Void>> tails = new ConcurrentHashMap<>();

    /**
     * Queues a step for {@code key}. The step is started (via {@code step.get()}) when every earlier
     * step for the same key has finished; the returned future mirrors the step's outcome.
     */
    public <T> CompletableFuture<T> submit(K key, Supplier<CompletableFuture<T>> step) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        CompletableFuture<Void> previous = tails.put(key, done);
        CompletableFuture<T> result = new CompletableFuture<>();
        CompletableFuture<?> after = previous == null ? CompletableFuture.completedFuture(null) : previous;
        after.whenComplete((ignored, error) -> {
            CompletableFuture<T> running;
            try {
                running = step.get();
            } catch (RuntimeException | Error failure) {
                running = new CompletableFuture<>();
                running.completeExceptionally(failure);
            }
            running.whenComplete((value, failure) -> {
                tails.remove(key, done);
                done.complete(null);
                if (failure != null) {
                    result.completeExceptionally(failure);
                } else {
                    result.complete(value);
                }
            });
        });
        return result;
    }

    /** Number of keys that currently have a step queued or running. Used by tests and diagnostics. */
    public int activeKeys() {
        return tails.size();
    }
}
