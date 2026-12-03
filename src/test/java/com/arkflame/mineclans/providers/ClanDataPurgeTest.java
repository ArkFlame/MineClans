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

    private void seedClanWithDataInEveryTable() {
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        String features = t.getFactions() + "_features";
        String upgrades = t.getFactions() + "_upgrades";
        String chestPages = t.getChests() + "_pages";
        UUID bankEntry = UUID.randomUUID();
        UUID clanBankRefund = UUID.randomUUID();
        UUID walletRefund = UUID.randomUUID();
        UUID warId = UUID.randomUUID();

        update("INSERT INTO " + t.getFactions() + " (faction_id, owner_id, display_name, name) VALUES (?, ?, ?, ?)",
                clan.toString(), member.toString(), "Clan", "clan");
        update("INSERT INTO " + t.getFactions() + " (faction_id, owner_id, display_name, name) VALUES (?, ?, ?, ?)",
                rival.toString(), otherMember.toString(), "Rival", "rival");
        update("INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "tag", "value", "CLN");
        update("INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "warp", "main", "1,2,3");
        update("INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "roles", "lieutenant", "ADMIN");
        update("INSERT INTO " + upgrades + " (faction_id, upgrade_key, upgrade_level) VALUES (?, ?, ?)",
                clan.toString(), "bank", 1);
        update("INSERT INTO " + t.getChests() + " (faction_id, chest_contents) VALUES (?, ?)", clan.toString(), "x");
        update("INSERT INTO " + chestPages + " (faction_id, page_number, chest_contents) VALUES (?, ?, ?)",
                clan.toString(), 1, "x");
        update("INSERT INTO " + t.getMembers() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                member.toString());
        update("INSERT INTO " + t.getMembers() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                otherMember.toString());
        update("INSERT INTO " + t.getInvited() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                invitee.toString());
        update("INSERT INTO " + t.getRanks() + " (player_id, player_rank) VALUES (?, ?)", member.toString(),
                "LEADER");
        update("INSERT INTO " + t.getPlayers() + " (player_id, faction_id, name) VALUES (?, ?, ?)",
                member.toString(), clan.toString(), "Alpha");
        update("INSERT INTO " + t.getRelations() + " (faction_id, target_faction_id, relation_type) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), "ENEMY");
        update("INSERT INTO " + t.getRelations() + " (faction_id, target_faction_id, relation_type) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), "ALLY");
        update("INSERT INTO " + t.getRelationRequests()
                + " (requester_id, target_id, relation_type, created_at) VALUES (?, ?, ?, ?)",
                clan.toString(), rival.toString(), "ALLY", 1L);
        update("INSERT INTO " + t.getRelationRequests()
                + " (requester_id, target_id, relation_type, created_at) VALUES (?, ?, ?, ?)",
                rival.toString(), clan.toString(), "TRUCE", 1L);
        update("INSERT INTO " + t.getScore() + " (faction_id, score) VALUES (?, ?)", clan.toString(), 10.0);
        update("INSERT INTO " + t.getChunks() + " (faction_id, chunk_x, chunk_z, server_name, world_name)"
                + " VALUES (?, ?, ?, ?, ?)", clan.toString(), 1, 2, "srv", "world");
        update("INSERT INTO " + t.getPlayerJoins() + " (event_id, faction_id, player_id, player_name, server_name,"
                + " joined_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)", UUID.randomUUID().toString(),
                clan.toString(), member.toString(), "Alpha", "srv");
        update("INSERT INTO " + t.getQuestProgress() + " (faction_id, quest_id, period_key, progress, completed,"
                + " claimed) VALUES (?, ?, ?, ?, ?, ?)", clan.toString(), "quest", "2026-12-03", 1, false, false);
        update("INSERT INTO " + t.getPerks() + " (faction_id, perk_key, expires_at) VALUES (?, ?, ?)",
                clan.toString(), "perk", 9999999999999L);
        update("INSERT INTO " + t.getProgress() + " (faction_id, experience, clan_level, upgrade_points)"
                + " VALUES (?, ?, ?, ?)", clan.toString(), 5L, 1, 2);
        update("INSERT INTO " + t.getBankLog() + " (faction_id, entry_id, player_id, player_name, action, amount,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", clan.toString(), bankEntry.toString(),
                member.toString(), "Alpha", "DEPOSIT", 5.0, 1L);
        update("INSERT INTO " + t.getUpgradeRefunds() + " (refund_id, player_id, faction_id, funds, money, items,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", clanBankRefund.toString(), member.toString(),
                clan.toString(), "CLAN_BANK", 3.0, "", 1L);
        update("INSERT INTO " + t.getUpgradeRefunds() + " (refund_id, player_id, faction_id, funds, money, items,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", walletRefund.toString(), otherMember.toString(),
                clan.toString(), "WALLET", 4.0, "", 1L);
        update("INSERT INTO " + t.getWars() + " (faction_id, enemy_id, started_at) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), 1L);
        update("INSERT INTO " + t.getWars() + " (faction_id, enemy_id, started_at) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), 1L);
        update("INSERT INTO " + t.getWarKills() + " (faction_id, enemy_id, kills) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), 2L);
        update("INSERT INTO " + t.getWarKills() + " (faction_id, enemy_id, kills) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), 3L);
        update("INSERT INTO " + t.getWarHistory() + " (war_id, attacker_id, attacker_name, defender_id,"
                + " defender_name, winner_id, winner_name, reason, attacker_kills, defender_kills, reward,"
                + " started_at, ended_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", warId.toString(),
                clan.toString(), "clan", rival.toString(), "rival", clan.toString(), "clan", "DONE", 1L, 0L,
                0.0, 1L, 2L);
        update("INSERT INTO " + t.getPlaytime() + " (player_id, seconds) VALUES (?, ?)", member.toString(), 100L);
        update("INSERT INTO " + t.getMarkerPreferences() + " (player_id, marker_key, enabled) VALUES (?, ?, ?)",
                member.toString(), "claims", true);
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
