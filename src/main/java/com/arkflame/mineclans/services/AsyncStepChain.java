package com.arkflame.mineclans.services;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Runs one asynchronous step per item, strictly in list order, without blocking the caller. The returned future
 * completes with one flag per item: true when that step reported success. A step that throws or fails is reported
 * to {@code onError} and counts as not done, and the chain moves on to the next item.
 *
 * <p>Used for refund payout on a region thread: the region never waits on the economy thread, and each step starts
 * only after the previous one finished, so two payouts never race for the same wallet.
 */
final class AsyncStepChain {
    private AsyncStepChain() {
    }

    static <T> CompletableFuture<boolean[]> runInOrder(List<T> items,
            Function<T, CompletableFuture<Boolean>> step, BiConsumer<Integer, Throwable> onError) {
        CompletableFuture<boolean[]> all = new CompletableFuture<>();
        next(items, step, onError, new boolean[items.size()], 0, all);
        return all;
    }

    private static <T> void next(List<T> items, Function<T, CompletableFuture<Boolean>> step,
            BiConsumer<Integer, Throwable> onError, boolean[] done, int index, CompletableFuture<boolean[]> all) {
        if (index == items.size()) {
            all.complete(done);
            return;
        }
        CompletableFuture<Boolean> one;
        try {
            one = step.apply(items.get(index));
        } catch (RuntimeException error) {
            onError.accept(index, error);
            next(items, step, onError, done, index + 1, all);
            return;
        }
        one.whenComplete((ok, error) -> {
            if (error != null) {
                onError.accept(index, error);
            } else {
                done[index] = Boolean.TRUE.equals(ok);
            }
            next(items, step, onError, done, index + 1, all);
        });
    }
}
