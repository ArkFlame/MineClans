package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;

/** Achievement grants on a real SQLite database: insert-if-absent, concurrent grants, and migration re-runs. */
public class ClanAchievementDAOTest {
    private static final Logger LOGGER = Logger.getLogger("ClanAchievementDAOTest");
    private static DatabaseExecutor executor;

    private File dir;
    private DatabaseProvider provider;
    private final UUID clan = UUID.randomUUID();

    @BeforeClass
    public static void startExecutor() {
        executor = new DatabaseExecutor();
    }

    @AfterClass
    public static void stopExecutor() {
        if (executor != null) {
            executor.shutdown();
        }
    }

    @Before
    public void openFreshDatabase() {
        dir = new File("target/clan-achievement-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
    }

    @After
    public void closeAndDelete() {
        if (provider != null) {
            provider.close();
        }
        deleteRecursively(dir);
    }

    @Test
    public void firstGrantInsertsAndSecondGrantIsANoOp() {
        ClanAchievementDAO dao = provider.getClanAchievementDAO();

        assertTrue(dao.grantIfAbsent(clan, "kills:10", 1000L));
        assertFalse(dao.grantIfAbsent(clan, "kills:10", 2000L));

        assertEquals(new HashSet<>(Arrays.asList("kills:10")), dao.granted(clan));
        assertEquals(Long.valueOf(1000L), dao.grantedAt(clan, "kills:10"));
    }

    @Test
    public void concurrentGrantsOfTheSameTierAreGrantedOnce() throws Exception {
        final ClanAchievementDAO dao = provider.getClanAchievementDAO();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                results.add(pool.submit(new Callable<Boolean>() {
                    @Override
                    public Boolean call() {
                        return dao.grantIfAbsent(clan, "members:5", System.currentTimeMillis());
                    }
                }));
            }
            int granted = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    granted++;
                }
            }
            assertEquals(1, granted);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, dao.granted(clan).size());
    }

    @Test
    public void grantsAreScopedByClanAndTier() {
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        UUID other = UUID.randomUUID();

        assertTrue(dao.grantIfAbsent(clan, "kills:10", 1L));
        assertTrue(dao.grantIfAbsent(clan, "level:2", 1L));
        assertTrue(dao.grantIfAbsent(other, "kills:10", 1L));

        assertEquals(new HashSet<>(Arrays.asList("kills:10", "level:2")), dao.granted(clan));
        assertEquals(1, dao.granted(other).size());
    }

    @Test
    public void migrationRunTwiceKeepsGrantsAndDoesNotFail() {
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        assertTrue(dao.grantIfAbsent(clan, "claims:10", 5L));

        new DatabaseMigrationRunner(provider, LOGGER).runMigrations();
        new DatabaseMigrationRunner(provider, LOGGER).runMigrations();

        assertEquals(new HashSet<>(Arrays.asList("claims:10")), provider.getClanAchievementDAO().granted(clan));
        assertFalse(provider.getClanAchievementDAO().grantIfAbsent(clan, "claims:10", 9L));
    }

    @Test
    public void deleteByClanRemovesOnlyThatClan() {
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        UUID other = UUID.randomUUID();
        dao.grantIfAbsent(clan, "kills:10", 1L);
        dao.grantIfAbsent(other, "kills:10", 1L);

        dao.deleteByClan(clan);

        assertEquals(0, dao.granted(clan).size());
        assertEquals(1, dao.granted(other).size());
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
