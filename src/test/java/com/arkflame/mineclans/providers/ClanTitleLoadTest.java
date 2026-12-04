package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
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
import com.arkflame.mineclans.features.ClanTitleCache;
import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;

/**
 * The title load path on a real SQLite database: grants are read from clan_achievements, turned into a title by the
 * pure rules, and cached. Checks that a clan's title is right on the first load with no prior achievements view.
 */
public class ClanTitleLoadTest {
    private static final Logger LOGGER = Logger.getLogger("ClanTitleLoadTest");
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
        dir = new File("target/clan-title-test-" + UUID.randomUUID());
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
    public void titleFromStoredGrantsIsLoadedWithoutAnAchievementsView() {
        UUID clan = UUID.randomUUID();
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        dao.grantIfAbsent(clan, "kills:10", 1000L);
        dao.grantIfAbsent(clan, "kills:100", 2000L);
        Map<String, List<Tier>> tracks = kills();
        ClanTitleCache cache = new ClanTitleCache();

        // The load itself: what the reward service runs on the database lane.
        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, AchievementRewards.titleFor(tracks, dao.granted(clan)));

        assertEquals("Reaper", cache.get(clan));
    }

    @Test
    public void clanWithNoGrantsLoadsWithoutATitle() {
        UUID clan = UUID.randomUUID();
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        dao.grantIfAbsent(clan, "kills:50", 1000L);
        ClanTitleCache cache = new ClanTitleCache();

        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, AchievementRewards.titleFor(kills(), dao.granted(clan)));

        assertNull(cache.get(clan));
        assertFalse(cache.beginLoad(clan));
    }

    @Test
    public void purgedClanLosesItsTitleOnceForgotten() {
        UUID clan = UUID.randomUUID();
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        dao.grantIfAbsent(clan, "kills:10", 1000L);
        ClanTitleCache cache = new ClanTitleCache();
        cache.put(clan, AchievementRewards.titleFor(kills(), dao.granted(clan)));

        dao.deleteByClan(clan);
        cache.forget(clan);

        assertNull(cache.get(clan));
        assertTrue(dao.granted(clan).isEmpty());
        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, AchievementRewards.titleFor(kills(), dao.granted(clan)));
        assertNull(cache.get(clan));
    }

    private static Map<String, List<Tier>> kills() {
        return Collections.singletonMap("kills", AchievementRewards.parseTrack("kills", Arrays.asList(
                map("at", 10, "title", "Slayer"),
                map("at", 100, "title", "Reaper"))));
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new java.util.HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], pairs[i + 1]);
        }
        return out;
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
