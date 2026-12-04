package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.AchievementRewards.Tier;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;

/**
 * A failed grant write must not be remembered as evaluated: the next evaluation of the same reached set has to retry
 * the write. Runs on a real SQLite database; the failure is a dropped table.
 */
public class AchievementSettleTest {
    private static final Logger LOGGER = Logger.getLogger("AchievementSettleTest");

    private File dir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;
    private final UUID clan = UUID.randomUUID();

    @Before
    public void openDatabase() {
        dir = new File("target/achievement-settle-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
    }

    @After
    public void closeDatabase() {
        if (provider != null) {
            provider.close();
        }
        if (executor != null) {
            executor.shutdown();
        }
        deleteRecursively(dir);
    }

    @Test
    public void failedWriteIsRetriedWhenTheReachedSetIsUnchanged() {
        List<Tier> due = dueKills10();
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(0L);
        ClanAchievementDAO dao = provider.getClanAchievementDAO();
        String table = MineClans.getSqlTableNames().getClanAchievements();
        provider.executeUpdateQuery("DROP TABLE " + table);

        try {
            AchievementRewardService.settle(debouncer, dao, clan, due, 1000L);
            fail("the grant write should fail while the table is missing");
        } catch (RuntimeException expected) {
            // the database error must surface to the caller
        }

        provider.executeUpdateQuery("CREATE TABLE " + table
                + " (clan_id CHAR(36) NOT NULL, tier_key VARCHAR(64) NOT NULL, granted_at BIGINT NOT NULL,"
                + " PRIMARY KEY (clan_id, tier_key))");
        List<Tier> granted = AchievementRewardService.settle(debouncer, dao, clan, due, 2000L);

        assertNotNull("the same reached set must be retried after a failed write", granted);
        assertEquals(1, granted.size());
        assertEquals(Collections.singleton("kills:10"), dao.granted(clan));
    }

    @Test
    public void unchangedSetAfterASuccessfulWriteIsSkipped() {
        List<Tier> due = dueKills10();
        AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(0L);
        ClanAchievementDAO dao = provider.getClanAchievementDAO();

        assertEquals(1, AchievementRewardService.settle(debouncer, dao, clan, due, 1000L).size());
        assertNull(AchievementRewardService.settle(debouncer, dao, clan, due, 2000L));
    }

    private static List<Tier> dueKills10() {
        Map<String, List<Tier>> tracks = Collections.singletonMap("kills",
                AchievementRewards.parseTrack("kills", Arrays.asList(10)));
        return AchievementRewards.due(tracks, Collections.singletonMap("kills", 10L));
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
