package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;

public class RefreshingCacheTest {
    /** Loads are held until the test completes them, so the tests control exactly when a refresh finishes. */
    private static final class Loads {
        final List<Callable<String>> started = new ArrayList<>();
        final List<CompletableFuture<String>> futures = new ArrayList<>();

        CompletableFuture<String> async(Callable<String> work) {
            started.add(work);
            CompletableFuture<String> future = new CompletableFuture<>();
            futures.add(future);
            return future;
        }

        /** Runs the latest started load and completes its future with the result. */
        void completeLatest(String value) {
            CompletableFuture<String> future = futures.get(futures.size() - 1);
            future.complete(value);
        }

        void failLatest() {
            futures.get(futures.size() - 1).completeExceptionally(new IllegalStateException("db down"));
        }
    }

    private static final class FakeClock implements RefreshingCache.Clock {
        long now;

        @Override
        public long nowMillis() {
            return now;
        }
    }

    @Test
    public void freshEntryIsServedWithoutAnotherLoad() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 8, clock);
        Loads loads = new Loads();
        cache.get("score:0", () -> "first", loads::async);
        loads.completeLatest("first");
        clock.now = 999;
        assertEquals("first", cache.get("score:0", () -> "second", loads::async).join());
        assertEquals(1, loads.started.size());
    }

    @Test
    public void staleEntryIsReturnedAtOnceAndRefreshedOnceForManyRequests() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 8, clock);
        Loads loads = new Loads();
        cache.get("k", () -> "old", loads::async);
        loads.completeLatest("old");

        clock.now = 1000;
        for (int i = 0; i < 50; i++) {
            // Stale value is returned immediately; the caller never waits on the loader.
            assertEquals("old", cache.get("k", () -> "unused", loads::async).join());
        }
        assertEquals("one refresh for 50 stale requests", 2, loads.started.size());

        loads.completeLatest("new");
        clock.now = 1001;
        assertEquals("new", cache.get("k", () -> "unused", loads::async).join());
        assertEquals(2, loads.started.size());
    }

    @Test
    public void concurrentRequestsWithNoValueShareOneInFlightLoad() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 8, clock);
        Loads loads = new Loads();
        CompletableFuture<String> first = cache.get("k", () -> "v", loads::async);
        for (int i = 0; i < 49; i++) {
            assertSame(first, cache.get("k", () -> "v", loads::async));
        }
        assertEquals(1, loads.started.size());
        loads.completeLatest("v");
        assertEquals("v", first.join());
    }

    @Test
    public void failedLoadIsNotCachedSoTheNextRequestLoadsAgain() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 8, clock);
        Loads loads = new Loads();
        cache.get("k", () -> "v", loads::async);
        loads.failLatest();
        assertEquals(0, cache.size());
        cache.get("k", () -> "v", loads::async);
        assertEquals(2, loads.started.size());
    }

    @Test
    public void storedKeysNeverExceedTheCapAndLeastRecentlyUsedIsEvicted() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 2, clock);
        Loads loads = new Loads();
        cache.get("a", () -> "a", loads::async);
        loads.completeLatest("a");
        cache.get("b", () -> "b", loads::async);
        loads.completeLatest("b");
        cache.get("a", () -> "a", loads::async); // touch a so b is the eldest
        cache.get("c", () -> "c", loads::async);
        loads.completeLatest("c");
        assertEquals(2, cache.size());
        int before = loads.started.size();
        cache.get("a", () -> "a", loads::async);
        assertEquals("a is still cached", before, loads.started.size());
        cache.get("b", () -> "b", loads::async);
        assertEquals("b was evicted and reloads", before + 1, loads.started.size());
    }

    @Test
    public void clearDropsEverythingSoTheNextRequestReloads() {
        FakeClock clock = new FakeClock();
        RefreshingCache<String, String> cache = new RefreshingCache<>(1000, 8, clock);
        Loads loads = new Loads();
        cache.get("k", () -> "v", loads::async);
        loads.completeLatest("v");
        cache.clear();
        assertFalse(cache.get("k", () -> "v", loads::async).isDone());
        assertTrue(loads.started.size() == 2);
    }
}
