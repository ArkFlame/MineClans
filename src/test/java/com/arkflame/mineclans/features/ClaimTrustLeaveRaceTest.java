package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;

/**
 * A sender who leaves the clan between the command and the database write must not add trust for the old clan. The
 * membership is read on the database lane, inside the write.
 */
public class ClaimTrustLeaveRaceTest {
    private static final Logger LOGGER = Logger.getLogger("ClaimTrustLeaveRaceTest");

    private File dir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;
    private final UUID sender = UUID.randomUUID();
    private final UUID clan = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();

    @Before
    public void openDatabase() {
        dir = new File("target/claim-trust-leave-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
        provider.executeUpdateQuery("INSERT INTO " + MineClans.getSqlTableNames().getPlayers()
                + " (player_id, faction_id) VALUES (?, ?)", sender.toString(), clan.toString());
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
    public void trustIsGrantedWhileTheSenderStillBelongsToTheClan() {
        ClaimTrustCache cache = new ClaimTrustCache(new ClaimTrustCacheTest.FakeStore());
        AddResult result = ClaimTrustFeature.addIfStillMember(players(), cache, sender, clan, target,
                false, false, false, 10);
        assertEquals(AddResult.ADDED, result);
        assertTrue(cache.snapshot(clan).contains(target));
    }

    @Test
    public void senderWhoLeftTheClanGetsNoTrustWrittenForIt() {
        ClaimTrustCache cache = new ClaimTrustCache(new ClaimTrustCacheTest.FakeStore());
        players().updateFactionId(sender, Optional.<UUID>empty());

        AddResult result = ClaimTrustFeature.addIfStillMember(players(), cache, sender, clan, target,
                false, false, false, 10);

        assertEquals(AddResult.NOT_MEMBER, result);
        assertFalse(cache.snapshot(clan).contains(target));
    }

    private FactionPlayerDAO players() {
        return provider.getFactionPlayerDAO();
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
