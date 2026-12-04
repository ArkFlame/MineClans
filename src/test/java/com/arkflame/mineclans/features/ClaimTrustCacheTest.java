package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;

/** Cache rules against an in-memory store: cold cache, limit, enemy refusal, purge, join cleanup, concurrency. */
public class ClaimTrustCacheTest {

    /** Thread-safe fake of the table: clan id to player ids, with a count of database calls. */
    static final class FakeStore implements ClaimTrustCache.Store {
        final Map<UUID, Set<UUID>> rows = new HashMap<>();
        final AtomicInteger loads = new AtomicInteger();

        @Override
        public synchronized Set<UUID> load(UUID clanId) {
            loads.incrementAndGet();
            Set<UUID> players = rows.get(clanId);
            return players == null ? new HashSet<UUID>() : new HashSet<>(players);
        }

        @Override
        public synchronized void add(UUID clanId, UUID playerId) {
            Set<UUID> players = rows.get(clanId);
            if (players == null) {
                players = new HashSet<>();
                rows.put(clanId, players);
            }
            if (!players.add(playerId)) {
                throw new IllegalStateException("duplicate row");
            }
        }

        @Override
        public synchronized int remove(UUID clanId, UUID playerId) {
            Set<UUID> players = rows.get(clanId);
            return players != null && players.remove(playerId) ? 1 : 0;
        }

        @Override
        public synchronized void deleteByPlayer(UUID playerId) {
            for (Set<UUID> players : rows.values()) {
                players.remove(playerId);
            }
        }

        synchronized int total() {
            int total = 0;
            for (Set<UUID> players : rows.values()) {
                total += players.size();
            }
            return total;
        }
    }

    private final UUID clan = UUID.randomUUID();
    private final UUID player = UUID.randomUUID();

    @Test
    public void coldCacheReturnsNullUntilLoaded() {
        FakeStore store = new FakeStore();
        store.rows.put(clan, new HashSet<>(java.util.Collections.singleton(player)));
        ClaimTrustCache cache = new ClaimTrustCache(store);
        assertNull(cache.cachedTrust(player, clan));
        assertFalse(cache.isLoaded(clan));
        cache.load(clan);
        assertTrue(cache.cachedTrust(player, clan));
        assertFalse(cache.cachedTrust(UUID.randomUUID(), clan));
    }

    @Test
    public void addThenRemoveRoundTripsThroughStore() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        assertEquals(AddResult.ADDED, cache.add(clan, player, false, false, false, 5));
        assertEquals(Boolean.TRUE, cache.cachedTrust(player, clan));
        assertEquals(1, store.total());
        assertTrue(cache.remove(clan, player));
        assertEquals(Boolean.FALSE, cache.cachedTrust(player, clan));
        assertEquals(0, store.total());
        assertFalse(cache.remove(clan, player));
    }

    @Test
    public void duplicateAddIsReportedNotStored() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        cache.add(clan, player, false, false, false, 5);
        assertEquals(AddResult.ALREADY_TRUSTED, cache.add(clan, player, false, false, false, 5));
        assertEquals(1, store.total());
    }

    @Test
    public void limitStopsTheNextAdd() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        for (int i = 0; i < 2; i++) {
            assertEquals(AddResult.ADDED, cache.add(clan, UUID.randomUUID(), false, false, false, 2));
        }
        assertEquals(AddResult.LIMIT_REACHED, cache.add(clan, UUID.randomUUID(), false, false, false, 2));
        assertEquals(2, store.total());
        assertEquals(2, cache.loadedSize(clan));
    }

    @Test
    public void enemyAndMemberAndSelfAreRefusedAndNotStored() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        assertEquals(AddResult.ENEMY, cache.add(clan, player, false, false, true, 5));
        assertEquals(AddResult.MEMBER, cache.add(clan, player, false, true, false, 5));
        assertEquals(AddResult.SELF, cache.add(clan, player, true, false, false, 5));
        assertEquals(0, store.total());
        assertEquals(Boolean.FALSE, cache.cachedTrust(player, clan));
    }

    @Test
    public void forgetPlayerRemovesFromEveryClan() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        UUID other = UUID.randomUUID();
        cache.add(clan, player, false, false, false, 5);
        cache.add(other, player, false, false, false, 5);
        cache.forgetPlayer(player);
        assertEquals(0, store.total());
        assertEquals(Boolean.FALSE, cache.cachedTrust(player, clan));
        assertEquals(Boolean.FALSE, cache.cachedTrust(player, other));
    }

    @Test
    public void forgetClanDropsMemoryOnly() {
        FakeStore store = new FakeStore();
        ClaimTrustCache cache = new ClaimTrustCache(store);
        cache.add(clan, player, false, false, false, 5);
        cache.forgetClan(clan);
        assertFalse(cache.isLoaded(clan));
        assertNull(cache.cachedTrust(player, clan));
    }

    @Test
    public void concurrentAddsNeverExceedTheLimit() throws InterruptedException {
        final FakeStore store = new FakeStore();
        final ClaimTrustCache cache = new ClaimTrustCache(store);
        final int max = 10;
        final int threads = 16;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger added = new AtomicInteger();
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Thread worker = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < 5; i++) {
                    if (cache.add(clan, UUID.randomUUID(), false, false, false, max) == AddResult.ADDED) {
                        added.incrementAndGet();
                    }
                }
            });
            workers.add(worker);
            worker.start();
        }
        start.countDown();
        for (Thread worker : workers) {
            worker.join();
        }
        assertEquals(max, added.get());
        assertEquals(max, store.total());
        assertEquals(max, cache.loadedSize(clan));
    }

    @Test
    public void concurrentAddAndRemoveKeepCacheAndStoreInStep() throws InterruptedException {
        final FakeStore store = new FakeStore();
        final ClaimTrustCache cache = new ClaimTrustCache(store);
        final UUID[] players = new UUID[8];
        for (int i = 0; i < players.length; i++) {
            players[i] = UUID.randomUUID();
        }
        final CountDownLatch start = new CountDownLatch(1);
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            final UUID target = players[t];
            Thread worker = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < 200; i++) {
                    cache.add(clan, target, false, false, false, 50);
                    cache.remove(clan, target);
                }
            });
            workers.add(worker);
            worker.start();
        }
        start.countDown();
        for (Thread worker : workers) {
            worker.join();
        }
        // Every add was followed by a remove on the same player, so both sides end empty and agree.
        assertEquals(0, store.total());
        assertEquals(0, cache.loadedSize(clan));
    }
}
