package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.arkflame.mineclans.features.AchievementRewards;
import com.arkflame.mineclans.features.AchievementRewards.Tier;
import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;

/**
 * Evaluating achievements again and again must grant each tier once. Runs on a real SQLite database, the same way the
 * debounced evaluator calls it on every change (kill, level, claim, join, leave).
 */
public class AchievementGrantOnceTest {
    private static final Logger LOGGER = Logger.getLogger("AchievementGrantOnceTest");
    private static DatabaseExecutor executor;

    private File dir;
    private DatabaseProvider provider;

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
        dir = new File("target/achievement-grant-once-" + UUID.randomUUID());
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
    public void repeatedEvaluationGrantsEachTierOnlyOnce() {
        UUID clan = UUID.randomUUID();
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        Map<String, List<Tier>> tracks = new HashMap<>();
        tracks.put("kills", AchievementRewards.parseTrack("kills", Arrays.asList(10, 50)));
        List<Tier> due = AchievementRewards.due(tracks, valuesOf("kills", 60L));

        List<Tier> first = AchievementRewards.grantNew(dao, clan, due, 1000L);
        List<Tier> second = AchievementRewards.grantNew(dao, clan, due, 2000L);

        assertEquals(2, first.size());
        assertTrue("the second evaluation must not grant anything again", second.isEmpty());
        assertEquals(Long.valueOf(1000L), dao.grantedAt(clan, "kills:10"));
    }

    @Test
    public void newlyReachedTierIsGrantedOnTheLaterEvaluation() {
        UUID clan = UUID.randomUUID();
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        Map<String, List<Tier>> tracks = new HashMap<>();
        tracks.put("kills", AchievementRewards.parseTrack("kills", Arrays.asList(10, 50)));

        AchievementRewards.grantNew(dao, clan, AchievementRewards.due(tracks, valuesOf("kills", 10L)), 1000L);
        List<Tier> later = AchievementRewards.grantNew(dao, clan,
                AchievementRewards.due(tracks, valuesOf("kills", 50L)), 2000L);

        assertEquals(1, later.size());
        assertEquals(50, later.get(0).threshold);
    }

    private static Map<String, Long> valuesOf(String track, long value) {
        Map<String, Long> values = new HashMap<>();
        values.put(track, value);
        return values;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }
}
