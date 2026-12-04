package com.arkflame.mineclans.scheduler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

/**
 * Scoped load check for one component: {@link EconomyThread} with an injected single-thread "global" executor and
 * several caller threads, each making economy calls. It counts hops and splits the time of every hop into waiting
 * (queued until the global thread picks it up) and doing (the Vault call itself). No wall-clock assertions: the test
 * only checks that every call was counted, and prints the composition so a batch API can be judged from it.
 */
public class EconomyHopCompositionTest {
    /** Callers in parallel, like region threads all paying out at once. */
    private static final int CALLERS = 8;
    /** Calls per caller: one economy call per simulated player in a loop. */
    private static final int CALLS_PER_CALLER = 250;
    /** Simulated Vault call cost, nanoseconds of busy work on the global thread. */
    private static final long VAULT_CALL_NANOS = 20_000L;

    private final AtomicLong hops = new AtomicLong();
    private final AtomicLong waitingNanos = new AtomicLong();
    private final AtomicLong doingNanos = new AtomicLong();

    private static void simulatedVaultCall() {
        long end = System.nanoTime() + VAULT_CALL_NANOS;
        while (System.nanoTime() < end) {
            Thread.onSpinWait();
        }
    }

    @Test
    public void perPlayerHopsSplitIntoWaitingAndDoing() throws Exception {
        ExecutorService global = Executors.newSingleThreadExecutor(r -> new Thread(r, "global-test"));
        try {
            EconomyThread thread = new EconomyThread(() -> false, task -> {
                long queued = System.nanoTime();
                global.execute(() -> {
                    long started = System.nanoTime();
                    waitingNanos.addAndGet(started - queued);
                    try {
                        task.run();
                    } finally {
                        doingNanos.addAndGet(System.nanoTime() - started);
                        hops.incrementAndGet();
                    }
                });
            });
            ExecutorService callers = Executors.newFixedThreadPool(CALLERS);
            List<Future<?>> futures = new ArrayList<>();
            for (int c = 0; c < CALLERS; c++) {
                futures.add(callers.submit(() -> {
                    for (int i = 0; i < CALLS_PER_CALLER; i++) {
                        thread.await(() -> {
                            simulatedVaultCall();
                            return null;
                        });
                    }
                    return null;
                }));
            }
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
            callers.shutdownNow();

            long total = (long) CALLERS * CALLS_PER_CALLER;
            long waiting = waitingNanos.get();
            long doing = doingNanos.get();
            assertEquals("every economy call is one hop", total, hops.get());
            assertTrue("the Vault work was measured", doing > 0);
            double share = 100.0 * waiting / (double) (waiting + doing);
            System.out.println("EconomyHopComposition callers=" + CALLERS + " hops=" + hops.get()
                    + " waitingNanos=" + waiting + " doingNanos=" + doing
                    + " waitingSharePct=" + String.format("%.1f", share));
        } finally {
            global.shutdownNow();
            global.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
