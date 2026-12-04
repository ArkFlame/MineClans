package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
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

import com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO;
import com.arkflame.mineclans.services.TaskRules;

/** Task counter on a real SQLite database: idempotent writes, concurrent increments, purge. */
public class ClanTaskDAOTest {
    private static final Logger LOGGER = Logger.getLogger("ClanTaskDAOTest");
    private static final TaskRules.Credit QUEST = TaskRules.quest(TaskRules.Weights.DEFAULT);
    private static final TaskRules.Credit WIN = TaskRules.event(TaskRules.Weights.DEFAULT, true, true);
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
        dir = new File("target/clan-task-test-" + UUID.randomUUID());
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
    public void firstRecordCountsAndRepeatOfSameKeyIsIgnored() {
        ClanTaskDAO dao = provider.getClanTaskDAO();

        ClanTaskDAO.Result first = dao.record(clan, "quest", "block-miner", "2026-12-04", QUEST, 1000L);
        assertTrue(first.added);
        assertEquals(1, first.totals.tasks);
        assertEquals(1, first.totals.quests);

        // A retried write for the same (clan, type, key, period) must not count twice.
        ClanTaskDAO.Result retry = dao.record(clan, "quest", "block-miner", "2026-12-04", QUEST, 2000L);
        assertFalse(retry.added);
        assertEquals(1, retry.totals.tasks);
        assertEquals(1, dao.load(clan).quests);
    }

    @Test
    public void samePeriodKeyOfNewPeriodCountsAgain() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        dao.record(clan, "quest", "block-miner", "2026-12-04", QUEST, 1000L);

        assertTrue(dao.record(clan, "quest", "block-miner", "2026-12-05", QUEST, 2000L).added);
        assertEquals(2, dao.load(clan).tasks);
    }

    @Test
    public void winCountsTwoTasksAndAWinAndAnEvent() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        ClanTaskDAO.Totals totals = dao.record(clan, "event", "bloodbath", "run-1", WIN, 1000L).totals;

        assertEquals(2, totals.tasks);
        assertEquals(1, totals.events);
        assertEquals(1, totals.wins);
        assertEquals(0, totals.quests);
    }

    @Test
    public void concurrentDistinctIncrementsAreAllCountedExactlyOnce() throws Exception {
        final ClanTaskDAO dao = provider.getClanTaskDAO();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                final String key = "quest-" + (i % 20);
                // Each key is submitted twice, so half of the calls are duplicates racing their twin.
                results.add(pool.submit(new Callable<Boolean>() {
                    @Override
                    public Boolean call() {
                        return dao.record(clan, "quest", key, "2026-12-04", QUEST, System.currentTimeMillis()).added;
                    }
                }));
            }
            int added = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    added++;
                }
            }
            assertEquals(20, added);
            assertEquals(20, dao.load(clan).tasks);
            assertEquals(20, dao.load(clan).quests);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void deleteRemovesStatsAndLogSoTheSameKeyCountsAgain() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        dao.record(clan, "quest", "block-miner", "2026-12-04", QUEST, 1000L);
        dao.delete(clan);

        assertEquals(0, dao.load(clan).tasks);
        assertTrue(dao.record(clan, "quest", "block-miner", "2026-12-04", QUEST, 2000L).added);
    }

    @Test
    public void otherClansAreUnaffected() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        UUID other = UUID.randomUUID();
        dao.record(clan, "quest", "a", "p", QUEST, 1L);
        dao.record(other, "quest", "a", "p", QUEST, 1L);
        dao.delete(clan);

        assertEquals(1, dao.load(other).tasks);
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
