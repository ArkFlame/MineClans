package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

public class OrderedLanesTest {

    @Test
    public void sameKeyStepsRunInSubmissionOrder() {
        OrderedLanes<String> lanes = new OrderedLanes<>();
        List<String> order = Collections.synchronizedList(new ArrayList<String>());
        CompletableFuture<String> first = new CompletableFuture<>();
        // The first step stays open until the test completes it, so the second must wait behind it.
        CompletableFuture<String> a = lanes.submit("clan", () -> {
            order.add("a-start");
            return first;
        });
        CompletableFuture<String> b = lanes.submit("clan", () -> {
            order.add("b-start");
            return CompletableFuture.completedFuture("b");
        });
        assertEquals(java.util.Collections.singletonList("a-start"), order);
        assertTrue(!b.isDone());

        first.complete("a");
        assertEquals("a", a.join());
        assertEquals("b", b.join());
        assertEquals(java.util.Arrays.asList("a-start", "b-start"), order);
        assertEquals(0, lanes.activeKeys());
    }

    @Test
    public void differentKeysDoNotWaitForEachOther() {
        OrderedLanes<String> lanes = new OrderedLanes<>();
        CompletableFuture<Void> blocked = new CompletableFuture<>();
        lanes.submit("one", () -> blocked);
        CompletableFuture<String> other = lanes.submit("two", () -> CompletableFuture.completedFuture("two"));
        assertEquals("two", other.join());
        blocked.complete(null);
        assertEquals(0, lanes.activeKeys());
    }

    @Test
    public void failedStepDoesNotBlockLaterSteps() {
        OrderedLanes<String> lanes = new OrderedLanes<>();
        CompletableFuture<String> failed = lanes.submit("clan", () -> {
            CompletableFuture<String> f = new CompletableFuture<>();
            f.completeExceptionally(new IllegalStateException("boom"));
            return f;
        });
        CompletableFuture<String> next = lanes.submit("clan", () -> CompletableFuture.completedFuture("next"));
        assertTrue(failed.isCompletedExceptionally());
        assertEquals("next", next.join());
        assertEquals(0, lanes.activeKeys());
    }

    @Test
    public void throwingStepFailsItsOwnFutureOnly() {
        OrderedLanes<String> lanes = new OrderedLanes<>();
        CompletableFuture<String> thrown = lanes.submit("clan", () -> {
            throw new IllegalArgumentException("bad");
        });
        CompletableFuture<String> next = lanes.submit("clan", () -> CompletableFuture.completedFuture("ok"));
        assertTrue(thrown.isCompletedExceptionally());
        assertEquals("ok", next.join());
    }

    @Test
    public void idleKeyIsForgotten() {
        OrderedLanes<String> lanes = new OrderedLanes<>();
        lanes.submit("clan", () -> CompletableFuture.completedFuture(1));
        assertEquals(0, lanes.activeKeys());
    }
}
