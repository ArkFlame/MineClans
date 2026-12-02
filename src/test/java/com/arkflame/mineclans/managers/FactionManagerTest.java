package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.arkflame.mineclans.providers.DatabaseExecutor;

public class FactionManagerTest {
    @Test
    public void factionNameMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionManager manager = new FactionManager(executor, () -> true);

            assertNull(manager.getFaction("missing"));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionIdMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionManager manager = new FactionManager(executor, () -> true);

            assertNull(manager.getFaction(UUID.randomUUID()));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionPlayerMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true);

            assertNull(manager.getOrLoad(UUID.randomUUID()));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionPlayerNameMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true);

            assertNull(manager.getOrLoad("missing"));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    private static final class NoopDatabaseExecutor extends DatabaseExecutor {
        private final AtomicInteger tasks = new AtomicInteger();

        @Override
        public CompletableFuture<Void> run(CheckedRunnable runnable) {
            tasks.incrementAndGet();
            return CompletableFuture.completedFuture(null);
        }
    }
}
