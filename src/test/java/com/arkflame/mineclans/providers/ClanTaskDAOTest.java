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

    @Test
    public void rankCountsClansWithMoreTasksAndTiesShareARank() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        UUID other = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        assertEquals(0, dao.rankOf(clan));

        dao.record(clan, "quest", "a", "2026-11-30", QUEST, MONDAY_NOON, 0, 0);
        dao.record(clan, "quest", "b", "2026-11-30", QUEST, MONDAY_NOON, 0, 0);
        dao.record(clan, "quest", "c", "2026-11-30", QUEST, MONDAY_NOON, 0, 0);
        dao.record(other, "event", "run", "run", WIN, MONDAY_NOON, 0, 0);
        dao.record(third, "quest", "a", "2026-11-30", QUEST, MONDAY_NOON, 0, 0);
        dao.record(third, "quest", "b", "2026-11-30", QUEST, MONDAY_NOON, 0, 0);

        // clan has 3 tasks; other and third both have 2 and share the second rank.
        assertEquals(1, dao.rankOf(clan));
        assertEquals(2, dao.rankOf(third));
        assertEquals(2, dao.rankOf(other));
    }

    private static final long DAY = 86_400_000L;
    private static final long MONDAY_NOON = java.time.Instant.parse("2026-11-30T12:00:00Z").toEpochMilli();

    @Test
    public void dailyCapStopsCountingOnceTheDayIsFull() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        assertTrue(dao.record(clan, "quest", "a", "2026-11-30", QUEST, MONDAY_NOON, 2, 0).added);
        assertTrue(dao.record(clan, "event", "run-1", "run-1", WIN, MONDAY_NOON + 1, 2, 0).added);

        // Third completion the same UTC day is refused: nothing logged, totals unchanged.
        ClanTaskDAO.Result refused = dao.record(clan, "quest", "b", "2026-11-30", QUEST, MONDAY_NOON + 2, 2, 0);
        assertFalse(refused.added);
        assertEquals(3, refused.totals.tasks);
        assertEquals(2, dao.load(clan).events + dao.load(clan).quests);

        // The next UTC day starts with an empty window and counts again.
        assertTrue(dao.record(clan, "quest", "b", "2026-12-01", QUEST, MONDAY_NOON + DAY, 2, 0).added);
    }

    @Test
    public void zeroCapsAreUnlimited() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        for (int i = 0; i < 6; i++) {
            assertTrue(dao.record(clan, "quest", "k" + i, "2026-11-30", QUEST, MONDAY_NOON + i, 0, 0).added);
        }
        assertEquals(6, dao.load(clan).quests);
    }

    @Test
    public void weeklyCapCountsAcrossTheWholeIsoWeek() {
        ClanTaskDAO dao = provider.getClanTaskDAO();
        // Monday and Thursday of the same ISO week share one window of two completions.
        assertTrue(dao.record(clan, "quest", "a", "2026-11-30", QUEST, MONDAY_NOON, 0, 2).added);
        assertTrue(dao.record(clan, "quest", "b", "2026-12-03", QUEST, MONDAY_NOON + 3 * DAY, 0, 2).added);
        assertFalse(dao.record(clan, "quest", "c", "2026-12-04", QUEST, MONDAY_NOON + 4 * DAY, 0, 2).added);
        // Monday 2026-12-07 opens the next week.
        assertTrue(dao.record(clan, "quest", "c", "2026-12-07", QUEST, MONDAY_NOON + 7 * DAY, 0, 2).added);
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
