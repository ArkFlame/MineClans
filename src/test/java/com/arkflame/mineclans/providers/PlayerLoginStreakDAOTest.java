package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO;

/** Login streak rows on a real SQLite database: upsert, persistence across reopen, and migration re-runs. */
public class PlayerLoginStreakDAOTest {
    private static final Logger LOGGER = Logger.getLogger("PlayerLoginStreakDAOTest");
    private static DatabaseExecutor executor;

    private File dir;
    private DatabaseProvider provider;
    private final UUID player = UUID.randomUUID();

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
        dir = new File("target/login-streak-test-" + UUID.randomUUID());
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
    public void unknownPlayerHasNoRowAndUpsertCreatesOne() {
        PlayerLoginStreakDAO dao = provider.getPlayerLoginStreakDAO();
        assertNull(dao.find(player));

        dao.save(player, 20_000L, 1);

        PlayerLoginStreakDAO.Row row = dao.find(player);
        assertEquals(20_000L, row.lastDay);
        assertEquals(1, row.streak);
    }

    @Test
    public void upsertReplacesTheExistingRow() {
        PlayerLoginStreakDAO dao = provider.getPlayerLoginStreakDAO();
        dao.save(player, 20_000L, 1);

        dao.save(player, 20_001L, 2);

        PlayerLoginStreakDAO.Row row = dao.find(player);
        assertEquals(20_001L, row.lastDay);
        assertEquals(2, row.streak);
    }

    @Test
    public void rowsSurviveReopen() {
        provider.getPlayerLoginStreakDAO().save(player, 20_005L, 6);
        provider.close();

        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);

        PlayerLoginStreakDAO.Row row = provider.getPlayerLoginStreakDAO().find(player);
        assertEquals(20_005L, row.lastDay);
        assertEquals(6, row.streak);
    }

    @Test
    public void migrationRunTwiceKeepsRowsAndDoesNotFail() {
        provider.getPlayerLoginStreakDAO().save(player, 20_010L, 3);

        new DatabaseMigrationRunner(provider, LOGGER).runMigrations();
        new DatabaseMigrationRunner(provider, LOGGER).runMigrations();

        assertEquals(3, provider.getPlayerLoginStreakDAO().find(player).streak);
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
