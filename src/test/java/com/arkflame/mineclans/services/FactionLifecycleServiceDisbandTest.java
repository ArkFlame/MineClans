package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.managers.FactionPlayerManager;

/**
 * Disband sequencing through the {@link FactionLifecycleService.LifecycleHost} seam: the tombstone stays set after a
 * committed delete, is released when the transaction fails, and the main-thread and cache purges run only after the
 * commit. Creation-fee refunds live in the command and ClanLifecycleOps layers and are not covered here.
 */
public class FactionLifecycleServiceDisbandTest {

    /** Host that records each touchpoint in order and runs server-thread work inline. */
    private static final class RecordingHost implements FactionLifecycleService.LifecycleHost {
        final DisbandTombstones tombstones = new DisbandTombstones();
        final List<String> calls = new ArrayList<>();

        @Override
        public DisbandTombstones tombstones() {
            return tombstones;
        }

        @Override
        public void runOnServerThread(Runnable task) {
            calls.add("serverThread");
            task.run();
        }

        @Override
        public void forgetClanCaches(UUID factionId) {
            calls.add("forgetClanCaches");
        }

        @Override
        public void forgetPluginServices(UUID factionId) {
            calls.add("forgetPluginServices");
        }

        @Override
        public void recordDisband(String clanName, String actorName) {
            calls.add("recordDisband:" + clanName);
        }
    }

    private static final Logger LOGGER = Logger.getLogger("FactionLifecycleServiceDisbandTest");

    private final DatabaseExecutor executor = new DatabaseExecutor();
    private File dir;
    private DatabaseProvider provider;
    private final FactionManager factionManager = new FactionManager(executor);
    private final LeaderboardManager leaderboards = new LeaderboardManager(executor, null);
    private final RecordingHost host = new RecordingHost();

    @Before
    public void openDatabase() throws Exception {
        dir = Files.createTempDirectory(new File("target").toPath().toFile().exists() ? new File("target").toPath() : new File(".").toPath(), "lifecycle-disband-").toFile();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
    }

    @After
    public void closeDatabase() {
        provider.close();
        executor.shutdown();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        dir.delete();
    }

    private FactionLifecycleService service() {
        return new FactionLifecycleService(executor, provider, factionManager,
                new FactionPlayerManager(executor), null, null, leaderboards, host);
    }

    private static Faction clan(String name) {
        Faction faction = new Faction(UUID.randomUUID());
        faction.setName(name);
        return faction;
    }

    @Test
    public void committedDeleteKeepsTheTombstoneSoLateWritesStayBlocked() throws Exception {
        Faction clan = clan("Alpha");
        host.tombstones.mark(clan.getId());

        service().commitDelete(clan, "admin");

        assertTrue("a committed disband must keep the clan marked", host.tombstones.isDisbanded(clan.getId()));
    }

    @Test
    public void purgesRunAfterTheCommitInTheExpectedOrder() throws Exception {
        Faction clan = clan("Alpha");
        host.tombstones.mark(clan.getId());

        service().commitDelete(clan, "admin");

        // Caches first (database-side state), then the main-thread stage, then the audit row. Faction lowercases names.
        assertEquals(Arrays.asList("forgetClanCaches", "serverThread", "forgetPluginServices", "recordDisband:alpha"),
                host.calls);
    }

    @Test
    public void failedTransactionReleasesTheTombstoneAndSkipsEveryPurge() throws Exception {
        Faction clan = clan("Alpha");
        host.tombstones.mark(clan.getId());
        provider.close();

        try {
            service().commitDelete(clan, "admin");
            fail("the failed transaction must propagate to the caller, which logs it");
        } catch (RuntimeException expected) {
            // the closed database refuses the transaction
        }

        assertFalse("a failed disband must not leave the clan half-disbanded", host.tombstones.isDisbanded(clan.getId()));
        assertTrue("no cache or main-thread purge may run before the commit", host.calls.isEmpty());
    }
}
