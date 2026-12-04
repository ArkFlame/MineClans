package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Disband completeness: seeds one clan with rows in every clan-keyed table, runs {@link ClanDataPurge#purge}
 * inside a transaction, and asserts that no clan-keyed row remains. Kept rows (war history, player-keyed
 * playtime and marker preferences, wallet refunds) are asserted to survive. Runs on a real SQLite database.
 */
public class ClanDataPurgeTest {
    private static final Logger LOGGER = Logger.getLogger("ClanDataPurgeTest");
    private static File templateDir;
    private static DatabaseExecutor executor;

    private File tempDir;
    private DatabaseProvider provider;

    private final UUID clan = UUID.randomUUID();
    private final UUID rival = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final UUID otherMember = UUID.randomUUID();
    private final UUID invitee = UUID.randomUUID();

    @BeforeClass
    public static void migrateTemplateDatabase() {
        templateDir = newDirectory("target/clan-purge-template-");
        executor = new DatabaseExecutor();
        new DatabaseProvider(DatabaseSettings.sqlite(templateDir, "test.db"), executor, LOGGER).close();
    }

    @AfterClass
    public static void removeTemplateDatabase() {
        if (executor != null) {
            executor.shutdown();
        }
        deleteRecursively(templateDir);
    }

    @Before
    public void setUp() throws IOException {
        tempDir = newDirectory("target/clan-purge-test-");
        File[] children = templateDir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isFile()) {
                    Files.copy(child.toPath(), new File(tempDir, child.getName()).toPath());
                }
            }
        }
        provider = new DatabaseProvider(DatabaseSettings.sqlite(tempDir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
        }
        deleteRecursively(tempDir);
    }

    @Test
    public void disbandRemovesEveryClanKeyedRow() {
        seedClanWithDataInEveryTable();
        List<Probe> probes = clanKeyedProbes();
        for (Probe probe : probes) {
            assertTrue("seed missing for " + probe.label, count(probe) > 0);
        }

        provider.withTransaction(conn -> {
            ClanDataPurge.purge(provider, clan);
            return null;
        });

        for (Probe probe : probes) {
            assertEquals("rows left behind in " + probe.label, 0, count(probe));
        }
    }

    @Test
    public void intentionallyKeptRowsSurviveDisband() {
        seedClanWithDataInEveryTable();
        provider.withTransaction(conn -> {
            ClanDataPurge.purge(provider, clan);
            return null;
        });

        String t = MineClans.getSqlTableNames().getWarHistory();
        assertEquals("war history is kept", 1, count(new Probe(t, "attacker_id = ?", "war history", clan)));
        String playtime = MineClans.getSqlTableNames().getPlaytime();
        assertEquals("playtime is player-keyed", 1, count(new Probe(playtime, "player_id = ?", "playtime", member)));
        String prefs = MineClans.getSqlTableNames().getMarkerPreferences();
        assertEquals("marker prefs are player-keyed", 1,
                count(new Probe(prefs, "player_id = ?", "marker prefs", member)));
        String refunds = MineClans.getSqlTableNames().getUpgradeRefunds();
        assertEquals("wallet refunds belong to the player", 1,
                count(new Probe(refunds, "faction_id = ? AND funds = ?", "wallet refund", clan, "WALLET")));
        String players = MineClans.getSqlTableNames().getPlayers();
        assertEquals("player rows survive, unlinked", 1,
                count(new Probe(players, "player_id = ?", "player row", member)));
    }

    /**
     * Drift guard: a table added later with a faction_id or clan_id column must either be probed above or be named in
     * the allow-list here with the reason it is kept. A new table that is neither fails this test.
     */
    @Test
    public void everyTableWithAClanColumnIsProbedOrAllowListed() {
        // Kept on purpose after a disband, each with the reason. Probed tables are checked by the test above.
        java.util.Map<String, String> allowList = new java.util.LinkedHashMap<>();
        allowList.put(MineClans.getSqlTableNames().getUpgradeRefunds(),
                "wallet refunds are owed to the player and paid on join; only CLAN_BANK rows are purged");
        java.util.Set<String> probed = new java.util.HashSet<>();
        for (Probe probe : clanKeyedProbes()) {
            probed.add(probe.table);
        }
        List<String> tables = new ArrayList<>();
        provider.executeSelectQuery("SELECT name FROM sqlite_master WHERE type = 'table'", new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                while (rows != null && rows.next()) {
                    tables.add(rows.getString(1));
                }
            }
        });
        List<String> unaccounted = new ArrayList<>();
        for (String table : tables) {
            if (probed.contains(table) || allowList.containsKey(table) || !hasClanColumn(table)) {
                continue;
            }
            unaccounted.add(table);
        }
        assertTrue("clan-keyed tables neither probed nor allow-listed: " + unaccounted, unaccounted.isEmpty());
    }

    private boolean hasClanColumn(String table) {
        final boolean[] found = { false };
        provider.executeSelectQuery("PRAGMA table_info(" + table + ")", new ResultSetProcessor() {
            @Override
            public void run(ResultSet columns) throws SQLException {
                while (columns != null && columns.next()) {
                    String name = columns.getString("name");
                    if ("faction_id".equals(name) || "clan_id".equals(name)) {
                        found[0] = true;
                    }
                }
            }
        });
        return found[0];
    }

    private void seedClanWithDataInEveryTable() {
        ClanSeedFixture.seedEveryClanTable(provider, clan, rival, member, otherMember, invitee);
    }

    /** Every clan-keyed table, plus the clan's own columns. Built from {@link MineClans.SqlTableNames}. */
    private List<Probe> clanKeyedProbes() {
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        List<Probe> probes = new ArrayList<>();
        probes.add(new Probe(t.getFactions(), "faction_id = ?", "factions", clan));
        probes.add(new Probe(t.getFactions() + "_features", "faction_id = ?", "faction features", clan));
        probes.add(new Probe(t.getFactions() + "_upgrades", "faction_id = ?", "upgrades", clan));
        probes.add(new Probe(t.getChests(), "faction_id = ?", "chests", clan));
        probes.add(new Probe(t.getChests() + "_pages", "faction_id = ?", "chest pages", clan));
        probes.add(new Probe(t.getChests() + "_parked", "faction_id = ?", "held chest pages", clan));
        probes.add(new Probe(t.getMembers(), "faction_id = ?", "members", clan));
        probes.add(new Probe(t.getInvited(), "faction_id = ?", "invites", clan));
        probes.add(new Probe(t.getRanks(), "player_id = ?", "ranks (member)", member));
        probes.add(new Probe(t.getRelations(), "faction_id = ? OR target_faction_id = ?", "relations", clan, clan));
        probes.add(new Probe(t.getRelationRequests(), "requester_id = ? OR target_id = ?",
                "relation requests", clan, clan));
        probes.add(new Probe(t.getScore(), "faction_id = ?", "score", clan));
        probes.add(new Probe(t.getChunks(), "faction_id = ?", "claimed chunks", clan));
        probes.add(new Probe(t.getPlayerJoins(), "faction_id = ?", "join history", clan));
        probes.add(new Probe(t.getQuestProgress(), "faction_id = ?", "quests", clan));
        probes.add(new Probe(t.getPerks(), "faction_id = ?", "perks", clan));
        probes.add(new Probe(t.getClanAchievements(), "clan_id = ?", "clan achievements", clan));
        probes.add(new Probe(t.getClaimTrust(), "clan_id = ?", "claim trust", clan));
        probes.add(new Probe(t.getClanTaskStats(), "clan_id = ?", "clan task totals", clan));
        probes.add(new Probe(t.getClanTaskLog(), "clan_id = ?", "clan task log", clan));
        probes.add(new Probe(t.getProgress(), "faction_id = ?", "clan progress", clan));
        probes.add(new Probe(t.getBankLog(), "faction_id = ?", "bank log", clan));
        probes.add(new Probe(t.getUpgradeRefunds(), "faction_id = ? AND funds = ?", "clan-bank refunds",
                clan, "CLAN_BANK"));
        probes.add(new Probe(t.getWars(), "faction_id = ? OR enemy_id = ?", "running wars", clan, clan));
        probes.add(new Probe(t.getWarKills(), "faction_id = ? OR enemy_id = ?", "war kills", clan, clan));
        probes.add(new Probe(t.getPlayers(), "faction_id = ?", "player links", clan));
        return probes;
    }

    private int count(Probe probe) {
        final int[] total = { 0 };
        provider.executeSelectQuery("SELECT COUNT(*) FROM " + probe.table + " WHERE " + probe.where,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            total[0] = rows.getInt(1);
                        }
                    }
                }, (Object[]) probe.params);
        return total[0];
    }

    private void update(String sql, Object... params) {
        provider.executeUpdateQuery(sql, params);
    }

    private static final class Probe {
        final String table;
        final String where;
        final String label;
        final Object[] params;

        Probe(String table, String where, String label, Object... params) {
            this.table = table;
            this.where = where;
            this.label = label;
            this.params = params;
        }
    }

    private static File newDirectory(String prefix) {
        File dir = new File(prefix + UUID.randomUUID());
        assertTrue(dir.mkdirs() || dir.isDirectory());
        return dir;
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
