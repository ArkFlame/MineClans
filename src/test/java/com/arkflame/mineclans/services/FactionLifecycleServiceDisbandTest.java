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
import java.util.concurrent.TimeUnit;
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
        public void forgetBankPrompts(java.util.Collection<UUID> memberIds) {
            calls.add("forgetBankPrompts");
            promptedMembers = new ArrayList<>(memberIds);
        }

        List<UUID> promptedMembers = new ArrayList<>();

        @Override
        public void recordDisband(String clanName, String actorName) {
            calls.add("recordDisband:" + clanName);
        }

        @Override
        public org.bukkit.entity.Player onlinePlayer(UUID playerId) {
            return null;
        }

        @Override
        public void memberLeft(org.bukkit.entity.Player player, Faction faction, boolean kicked) {
            calls.add("memberLeft");
        }

        @Override
        public void clanChanged(UUID factionId) {
            calls.add("clanChanged");
        }

        @Override
        public void removeMember(Faction faction, UUID playerId) {
            calls.add("removeMember");
        }
    }

    /**
     * The one cleanup table every committed removal must follow, whichever entry point started it: caches first, then
     * the main-thread stage, then plugin services, then the members' pending bank prompts, then the audit row. Admin
     * delete and disband both use it.
     */
    private static List<String> cleanupTable(String lowerCaseClanName) {
        return Arrays.asList("forgetClanCaches", "serverThread", "forgetPluginServices", "forgetBankPrompts",
                "recordDisband:" + lowerCaseClanName);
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

        // Faction lowercases names.
        assertEquals(cleanupTable("alpha"), host.calls);
    }

    @Test
    public void adminDeleteAndDisbandRunTheSameCleanupTable() throws Exception {
        Faction admin = clan("Alpha");
        factionManager.cache(admin);
        service().deleteAsAdmin("Alpha", null).get(10, TimeUnit.SECONDS);
        List<String> adminCalls = new ArrayList<>(host.calls);
        host.calls.clear();

        Faction disbanded = clan("Bravo");
        UUID owner = UUID.randomUUID();
        disbanded.setOwner(owner);
        disbanded.setMembers(new java.util.ArrayList<>(Arrays.asList(owner)));
        factionManager.cache(disbanded);
        service().disbandFaction(disbanded.getId(), owner).get(10, TimeUnit.SECONDS);
        List<String> disbandCalls = new ArrayList<>(host.calls);

        assertEquals("admin delete must run the shared cleanup table", cleanupTable("alpha"), adminCalls);
        assertEquals("disband must run the same shared cleanup table", cleanupTable("bravo"), disbandCalls);
    }

    @Test
    public void disbandDropsEveryMembersPendingBankPrompt() throws Exception {
        Faction clan = clan("Charlie");
        UUID owner = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        clan.setOwner(owner);
        clan.setMembers(new java.util.ArrayList<>(Arrays.asList(owner, member)));
        host.tombstones.mark(clan.getId());

        service().commitDelete(clan, "admin");

        assertEquals("the bank prompt cleanup gets the clan's members", Arrays.asList(owner, member),
                host.promptedMembers);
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
