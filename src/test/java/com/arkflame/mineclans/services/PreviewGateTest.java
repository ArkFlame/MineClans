package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

/** Menu preview fill: the late value lands only on a current, open menu, and always on the queued viewer hop. */
public class PreviewGateTest {

    /** Hop fake: queues the viewer task so the test decides when the viewer thread runs it. */
    private static final class ViewerThread {
        final List<Runnable> queue = new ArrayList<>();

        void post(Runnable task) {
            queue.add(task);
        }

        void drain() {
            for (Runnable task : new ArrayList<>(queue)) {
                task.run();
            }
            queue.clear();
        }
    }

    @Test
    public void valueLandsWhenTheMenuIsStillOpenAndCurrent() {
        PreviewGate gate = new PreviewGate();
        ViewerThread viewer = new ViewerThread();
        CompletableFuture<String> balance = new CompletableFuture<>();
        List<String> shown = new ArrayList<>();
        long render = gate.beginRender();

        gate.fill(render, balance, viewer::post, () -> true, (value, error) -> shown.add(value));

        // The economy thread completes the future. The lore is not touched until the viewer thread runs the hop.
        balance.complete("100");
        assertEquals(new ArrayList<String>(), shown);
        viewer.drain();
        assertEquals(Arrays.asList("100"), shown);
    }

    @Test
    public void closedMenuNeverReceivesTheLateValue() {
        PreviewGate gate = new PreviewGate();
        ViewerThread viewer = new ViewerThread();
        CompletableFuture<String> balance = new CompletableFuture<>();
        List<String> shown = new ArrayList<>();
        boolean[] open = {true};
        long render = gate.beginRender();

        gate.fill(render, balance, viewer::post, () -> open[0], (value, error) -> shown.add(value));
        balance.complete("100");
        open[0] = false; // the viewer closed the menu before the hop ran
        viewer.drain();

        assertEquals(new ArrayList<String>(), shown);
    }

    @Test
    public void staleRenderIsDroppedWhenANewerRenderStarted() {
        PreviewGate gate = new PreviewGate();
        ViewerThread viewer = new ViewerThread();
        CompletableFuture<String> first = new CompletableFuture<>();
        CompletableFuture<String> second = new CompletableFuture<>();
        List<String> shown = new ArrayList<>();

        long firstRender = gate.beginRender();
        gate.fill(firstRender, first, viewer::post, () -> true, (value, error) -> shown.add("first:" + value));
        long secondRender = gate.beginRender();
        gate.fill(secondRender, second, viewer::post, () -> true, (value, error) -> shown.add("second:" + value));

        first.complete("old");
        second.complete("new");
        viewer.drain();

        assertEquals(Arrays.asList("second:new"), shown);
        assertFalse(gate.isCurrent(firstRender));
    }

    @Test
    public void failureIsPassedToTheHopWithoutBlockingTheCaller() {
        PreviewGate gate = new PreviewGate();
        ViewerThread viewer = new ViewerThread();
        CompletableFuture<String> balance = new CompletableFuture<>();
        List<Throwable> errors = new ArrayList<>();
        long render = gate.beginRender();

        gate.fill(render, balance, viewer::post, () -> true, (value, error) -> errors.add(error));
        balance.completeExceptionally(new IllegalStateException("vault"));
        viewer.drain();

        assertEquals(1, errors.size());
        assertTrue(errors.get(0) instanceof IllegalStateException);
    }
}
