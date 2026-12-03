package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseExecutor;

public class FactionPlayerCacheTest {
    @Test
    public void evictsBothIndexesWithoutEvictingOnlinePlayers() {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true, 1);
            FactionPlayer online = manager.cache(player("Online"));
            manager.markOnline(online.getPlayerId());
            FactionPlayer oldest = manager.cache(player("Oldest"));
            FactionPlayer newest = manager.cache(player("Newest"));

            assertNull(manager.getIfCached(oldest.getPlayerId()));
            assertNull(manager.getIfCached("Oldest"));
            assertSame(online, manager.getIfCached(online.getPlayerId()));
            assertSame(online, manager.getIfCached("Online"));
            assertSame(newest, manager.getIfCached("Newest"));
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void concurrentLoadsShareOnePlayerInstance() throws Exception {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true, 1);
            FactionPlayer first = player("Player");
            FactionPlayer second = new FactionPlayer(first.getPlayerId());
            second.setName(first.getName());
            CountDownLatch start = new CountDownLatch(1);
            Future<FactionPlayer> byName = executor.supply(() -> {
                start.await();
                return manager.cache(first);
            });
            Future<FactionPlayer> byId = executor.supply(() -> {
                start.await();
                return manager.cache(second);
            });
            start.countDown();

            FactionPlayer canonical = byName.get(5, TimeUnit.SECONDS);
            assertSame(canonical, byId.get(5, TimeUnit.SECONDS));
            assertSame(canonical, manager.getIfCached(first.getPlayerId()));
            assertSame(canonical, manager.getIfCached(first.getName()));
        } finally {
            executor.shutdown();
        }
    }

    /** A first-time player has no stored name yet; caching must still work so they can create a clan. */
    @Test
    public void cachesBlankProfileOfFirstTimePlayer() {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true, 4);
            FactionPlayer blank = new FactionPlayer(UUID.randomUUID());
            assertSame(blank, manager.cache(blank));
            assertSame(blank, manager.getIfCached(blank.getPlayerId()));
        } finally {
            executor.shutdown();
        }
    }

    private static FactionPlayer player(String name) {
        FactionPlayer player = new FactionPlayer(UUID.randomUUID());
        player.setName(name);
        return player;
    }
}
