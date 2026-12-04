package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.ClanSeedFixture;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * End to end: one seeded clan on a real SQLite database, deleted through {@link FactionLifecycleService#commitDelete}
 * with a recording host. The clan's rows must be gone from every clan-keyed table, the rows that are kept must survive,
 * and the host touchpoints must run in the documented order.
 */
public class FactionLifecycleCommitDeleteSqliteTest {
    private static final Logger LOGGER = Logger.getLogger("FactionLifecycleCommitDeleteSqliteTest");

    /** Records each host touchpoint in order and runs server-thread work inline. */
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
        }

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
        }

        @Override
        public void clanChanged(UUID factionId) {
        }

        @Override
        public void removeMember(Faction faction, UUID playerId) {
        }
    }

    private final DatabaseExecutor executor = new DatabaseExecutor();
    private final FactionManager factionManager = new FactionManager(executor);
    private final LeaderboardManager leaderboards = new LeaderboardManager(executor, null);
    private final RecordingHost host = new RecordingHost();

    private final UUID rival = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final UUID otherMember = UUID.randomUUID();
    private final UUID invitee = UUID.randomUUID();

    private File dir;
    private DatabaseProvider provider;

    @Before
    public void openDatabase() throws Exception {
        File base = new File("target");
        base.mkdirs();
        dir = Files.createTempDirectory(base.toPath(), "commit-delete-").toFile();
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

    private int count(String table, String where, Object... params) {
        final int[] total = { 0 };
        provider.executeSelectQuery("SELECT COUNT(*) FROM " + table + " WHERE " + where, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                if (rows.next()) {
                    total[0] = rows.getInt(1);
                }
            }
        }, params);
        return total[0];
    }

    @Test
    public void commitDeleteRemovesTheClanFromEveryClanKeyedTable() throws Exception {
        Faction clan = new Faction(UUID.randomUUID());
        clan.setName("clan");
        ClanSeedFixture.seedEveryClanTable(provider, clan.getId(), rival, member, otherMember, invitee);
        String id = clan.getId().toString();
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        assertEquals("seed must create the clan row", 1, count(t.getFactions(), "faction_id = ?", id));
        assertEquals("seed must create member rows", 2, count(t.getMembers(), "faction_id = ?", id));

        service().commitDelete(clan, "admin");

        String[][] gone = {
                { t.getFactions(), "faction_id = ?" },
                { t.getFactions() + "_features", "faction_id = ?" },
                { t.getFactions() + "_upgrades", "faction_id = ?" },
                { t.getChests(), "faction_id = ?" },
                { t.getChests() + "_pages", "faction_id = ?" },
                { t.getMembers(), "faction_id = ?" },
                { t.getInvited(), "faction_id = ?" },
                { t.getRelations(), "faction_id = ? OR target_faction_id = ?" },
                { t.getRelationRequests(), "requester_id = ? OR target_id = ?" },
                { t.getScore(), "faction_id = ?" },
                { t.getChunks(), "faction_id = ?" },
                { t.getPlayerJoins(), "faction_id = ?" },
                { t.getQuestProgress(), "faction_id = ?" },
                { t.getPerks(), "faction_id = ?" },
                { t.getProgress(), "faction_id = ?" },
                { t.getBankLog(), "faction_id = ?" },
                { t.getWars(), "faction_id = ? OR enemy_id = ?" },
                { t.getWarKills(), "faction_id = ? OR enemy_id = ?" },
                { t.getPlayers(), "faction_id = ?" },
        };
        for (String[] probe : gone) {
            int params = probe[1].split("\\?", -1).length - 1;
            Object[] values = new Object[params];
            Arrays.fill(values, id);
            assertEquals("rows left behind in " + probe[0], 0, count(probe[0], probe[1], values));
        }
    }

    @Test
    public void rowsThatAreKeptSurviveTheDelete() throws Exception {
        Faction clan = new Faction(UUID.randomUUID());
        clan.setName("clan");
        ClanSeedFixture.seedEveryClanTable(provider, clan.getId(), rival, member, otherMember, invitee);
        String id = clan.getId().toString();
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();

        service().commitDelete(clan, "admin");

        assertEquals("war history is a ledger and is kept", 1, count(t.getWarHistory(), "attacker_id = ?", id));
        assertEquals("wallet refunds belong to the player", 1,
                count(t.getUpgradeRefunds(), "faction_id = ? AND funds = ?", id, "WALLET"));
        assertEquals("playtime is player-keyed", 1, count(t.getPlaytime(), "player_id = ?", member.toString()));
        assertEquals("marker preferences are player-keyed", 1,
                count(t.getMarkerPreferences(), "player_id = ?", member.toString()));
        assertEquals("player rows survive, unlinked", 1, count(t.getPlayers(), "player_id = ?", member.toString()));
    }

    @Test
    public void hostTouchpointsRunInTheDocumentedOrderAfterTheCommit() throws Exception {
        Faction clan = new Faction(UUID.randomUUID());
        clan.setName("clan");
        ClanSeedFixture.seedEveryClanTable(provider, clan.getId(), rival, member, otherMember, invitee);
        host.tombstones.mark(clan.getId());

        service().commitDelete(clan, "admin");

        assertEquals("caches first, then the server thread stage, then the audit row",
                Arrays.asList("forgetClanCaches", "serverThread", "forgetPluginServices", "recordDisband:clan"),
                host.calls);
        assertTrue("a committed delete keeps the tombstone", host.tombstones.isDisbanded(clan.getId()));
    }
}
