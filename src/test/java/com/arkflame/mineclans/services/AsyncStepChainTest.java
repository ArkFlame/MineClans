package com.arkflame.mineclans.services;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

/** Refund payout chain: the caller never waits, steps run in order, failures are reported and skipped. */
public class AsyncStepChainTest {

    @Test
    public void callerReturnsWhileTheFirstStepIsParked() {
        // Fake economy thread: the deposit completes only when the test releases it.
        CompletableFuture<Boolean> parked = new CompletableFuture<>();
        List<String> started = new ArrayList<>();
        CompletableFuture<boolean[]> chain = AsyncStepChain.runInOrder(Arrays.asList("a", "b"), item -> {
            started.add(item);
            return item.equals("a") ? parked : CompletableFuture.completedFuture(true);
        }, (index, error) -> { });

        // The region caller got the future back at once and nothing after the parked step has started.
        assertFalse(chain.isDone());
        assertEquals(Arrays.asList("a"), started);

        parked.complete(true);
        assertArrayEquals(new boolean[] {true, true}, chain.join());
        assertEquals(Arrays.asList("a", "b"), started);
    }

    @Test
    public void stepsRunStrictlyInOrder() {
        List<CompletableFuture<Boolean>> pending = new ArrayList<>();
        List<Integer> order = new ArrayList<>();
        CompletableFuture<boolean[]> chain = AsyncStepChain.runInOrder(Arrays.asList(1, 2, 3), item -> {
            order.add(item);
            CompletableFuture<Boolean> step = new CompletableFuture<>();
            pending.add(step);
            return step;
        }, (index, error) -> { });
        assertEquals(Arrays.asList(1), order);
        pending.get(0).complete(true);
        assertEquals(Arrays.asList(1, 2), order);
        pending.get(1).complete(false);
        pending.get(2).complete(true);
        assertArrayEquals(new boolean[] {true, false, true}, chain.join());
        assertEquals(Arrays.asList(1, 2, 3), order);
    }

    @Test
    public void failedAndThrowingStepsAreReportedAndDoNotStopTheChain() {
        List<Integer> reported = new ArrayList<>();
        CompletableFuture<boolean[]> chain = AsyncStepChain.runInOrder(Arrays.asList("ok", "throws", "fails", "ok2"),
                item -> {
                    if (item.equals("throws")) throw new IllegalStateException("sync");
                    if (item.equals("fails")) {
                        CompletableFuture<Boolean> failed = new CompletableFuture<>();
                        failed.completeExceptionally(new RuntimeException("async"));
                        return failed;
                    }
                    return CompletableFuture.completedFuture(true);
                }, (index, error) -> reported.add(index));

        assertArrayEquals(new boolean[] {true, false, false, true}, chain.join());
        assertEquals(Arrays.asList(1, 2), reported);
    }

    @Test
    public void emptyListCompletesAtOnce() {
        assertTrue(AsyncStepChain.runInOrder(new ArrayList<String>(), item -> null, (index, error) -> { }).isDone());
    }
}
