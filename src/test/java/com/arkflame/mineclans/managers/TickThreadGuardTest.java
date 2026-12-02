package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;

public class TickThreadGuardTest {
    private File tempDir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;

    @Before
    public void setUp() {
        tempDir = new File("target/tick-guard-test-" + UUID.randomUUID());
        tempDir.mkdirs();
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(tempDir, "test.db"), executor,
                Logger.getLogger("TickGuardTest"));
    }

    @After
    public void tearDown() {
        MineClans.setServerTickThreadOverrideForTest(null);
        if (provider != null) provider.close();
        if (executor != null) executor.shutdown();
        deleteRecursively(tempDir);
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursively(child);
        file.delete();
    }

    @Test
    public void cacheMissOnTickThreadDoesNotExecuteSql() {
        AtomicInteger tasks = new AtomicInteger();
        DatabaseExecutor countingExecutor = new DatabaseExecutor() {
            @Override
            public java.util.concurrent.CompletableFuture<Void> run(CheckedRunnable runnable) {
                tasks.incrementAndGet();
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }
        };
        try {
            MineClans.setServerTickThreadOverrideForTest(() -> true);
            FactionManager factionManager = new FactionManager(countingExecutor, MineClans::isServerTickThread);
            FactionPlayerManager playerManager = new FactionPlayerManager(countingExecutor, MineClans::isServerTickThread);
            long before = provider.getMainThreadWarningCount();

            assertNull(factionManager.getFaction(UUID.randomUUID()));
            assertNull(factionManager.getFaction("missing"));
            assertNull(playerManager.getOrLoad(UUID.randomUUID()));
            assertNull(playerManager.getOrLoad("missing"));

            assertEquals(4, tasks.get());
            assertEquals(before, provider.getMainThreadWarningCount());
        } finally {
            MineClans.setServerTickThreadOverrideForTest(null);
            countingExecutor.shutdown();
        }
    }

    @Test
    public void dbExecutorThreadSelectDoesNotIncrementTickWarning() {
        MineClans.setServerTickThreadOverrideForTest(() -> false);
        long before = provider.getMainThreadWarningCount();
        executor.run(() -> provider.executeSelectQuery("SELECT 1",
                new com.arkflame.mineclans.providers.processors.ResultSetProcessor() {
                    @Override
                    public void run(java.sql.ResultSet resultSet) {
                    }
                })).join();
        assertEquals(before, provider.getMainThreadWarningCount());
    }
}
