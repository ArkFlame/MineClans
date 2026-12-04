package com.arkflame.mineclans.api.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.junit.Test;

/**
 * Guard for the non-blocking cancellable dispatch. A caller off the primary thread must get its future back at once,
 * and the listener must run only when the hop runs it.
 */
public class EventDispatcherAsyncTest {

    /** A cancellable event whose listeners are simulated by the test's dispatch function. */
    static final class Probe extends Event implements Cancellable {
        private static final HandlerList HANDLERS = new HandlerList();
        private boolean cancelled;

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public void setCancelled(boolean value) {
            cancelled = value;
        }
    }

    @Test
    public void primaryThreadDispatchesInlineAndNeverHops() throws Exception {
        Probe probe = new Probe();
        List<Runnable> hopped = new ArrayList<>();
        CompletableFuture<Boolean> result = EventDispatcher.cancelledAsync(probe, () -> true, hopped::add,
                event -> ((Cancellable) event).setCancelled(true));
        assertTrue(result.isDone());
        assertTrue(result.get(1, TimeUnit.SECONDS));
        assertTrue("the primary thread must not queue a hop", hopped.isEmpty());
    }

    /** A region caller gets the future back at once; the listener runs only when the queued hop runs. */
    @Test
    public void offPrimaryCallerReturnsAtOnceAndCompletesWhenTheHopRuns() throws Exception {
        Probe probe = new Probe();
        List<Runnable> queued = new ArrayList<>();
        boolean[] dispatched = {false};
        CompletableFuture<Boolean> result = EventDispatcher.cancelledAsync(probe, () -> false, queued::add, event -> {
            dispatched[0] = true;
            ((Cancellable) event).setCancelled(true);
        });
        assertFalse("the caller must not wait for the primary thread", result.isDone());
        assertFalse("nothing is dispatched before the hop runs", dispatched[0]);
        assertEquals(1, queued.size());

        queued.get(0).run();
        assertTrue(dispatched[0]);
        assertTrue(result.get(1, TimeUnit.SECONDS));
    }

    @Test
    public void uncancelledEventCompletesFalse() throws Exception {
        List<Runnable> queued = new ArrayList<>();
        CompletableFuture<Boolean> result = EventDispatcher.cancelledAsync(new Probe(), () -> false, queued::add,
                event -> {
                });
        queued.get(0).run();
        assertFalse(result.get(1, TimeUnit.SECONDS));
    }

    @Test
    public void listenerFailureCompletesExceptionally() {
        List<Runnable> queued = new ArrayList<>();
        CompletableFuture<Boolean> result = EventDispatcher.cancelledAsync(new Probe(), () -> false, queued::add,
                event -> {
                    throw new IllegalStateException("listener broke");
                });
        queued.get(0).run();
        assertTrue(result.isCompletedExceptionally());
    }

    @Test
    public void refusedHopCompletesExceptionallyWithoutDispatching() {
        boolean[] dispatched = {false};
        CompletableFuture<Boolean> result = EventDispatcher.cancelledAsync(new Probe(), () -> false, task -> {
            throw new RejectedExecutionException("shutting down");
        }, event -> dispatched[0] = true);
        assertTrue(result.isCompletedExceptionally());
        assertFalse(dispatched[0]);
    }
}
