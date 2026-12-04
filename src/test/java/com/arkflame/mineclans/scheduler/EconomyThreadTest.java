package com.arkflame.mineclans.scheduler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class EconomyThreadTest {
    private static final String SERVER = "test-server-thread";

    private ExecutorService server;
    private final List<String> hopped = new ArrayList<>();

    @Before
    public void startServer() {
        server = Executors.newSingleThreadExecutor(r -> new Thread(r, SERVER));
    }

    @After
    public void stopServer() throws InterruptedException {
        server.shutdownNow();
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static boolean onServer() {
        return SERVER.equals(Thread.currentThread().getName());
    }

    /** Hop that records every task it accepts, then forwards it to the real test server thread. */
    private EconomyThread hop() {
        return new EconomyThread(EconomyThreadTest::onServer, task -> {
            hopped.add("hop");
            server.execute(task);
        });
    }

    @Test
    public void asyncCallerHopsAndResultPropagates() throws Exception {
        String ranOn = hop().submit(() -> Thread.currentThread().getName()).get(5, TimeUnit.SECONDS);
        assertEquals(SERVER, ranOn);
        assertEquals(1, hopped.size());
    }

    @Test
    public void serverThreadCallerRunsInlineWithoutHopping() throws Exception {
        Future<String> ranOn = server.submit(() -> hop().submit(() -> Thread.currentThread().getName()).get());
        assertEquals(SERVER, ranOn.get(5, TimeUnit.SECONDS));
        assertTrue("on the server thread the hop must not be used", hopped.isEmpty());
    }

    @Test
    public void awaitReturnsTheValueFromTheServerThread() {
        assertEquals(SERVER, hop().await(() -> Thread.currentThread().getName()));
        assertEquals(1, hopped.size());
    }

    @Test
    public void awaitOnServerThreadIsInline() throws Exception {
        Future<String> ranOn = server.submit(() -> hop().await(() -> Thread.currentThread().getName()));
        assertEquals(SERVER, ranOn.get(5, TimeUnit.SECONDS));
        assertTrue(hopped.isEmpty());
    }

    @Test
    public void exceptionsFailTheFutureAndRethrowFromAwait() throws Exception {
        IllegalStateException boom = new IllegalStateException("vault down");
        CompletableFuture<Object> future = hop().submit(() -> {
            throw boom;
        });
        try {
            future.get(5, TimeUnit.SECONDS);
            fail("expected the future to fail");
        } catch (java.util.concurrent.ExecutionException expected) {
            assertSame(boom, expected.getCause());
        }
        try {
            hop().await(() -> {
                throw boom;
            });
            fail("expected await to rethrow");
        } catch (IllegalStateException expected) {
            assertSame(boom, expected);
        }
    }

    @Test
    public void rejectedHopCompletesExceptionally() {
        EconomyThread rejecting = new EconomyThread(() -> false, task -> {
            throw new RejectedExecutionException("shut down");
        });
        CompletableFuture<String> future = rejecting.submit(() -> "never");
        assertTrue(future.isCompletedExceptionally());
    }
}
