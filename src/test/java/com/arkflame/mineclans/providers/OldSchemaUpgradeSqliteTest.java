package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Upgrade from the first SQLite schema to the current one. The fixture is the players and factions tables exactly as
 * the SQLite storage commit (014e0fb) created them: no name_lower column, no player_id key migration to CHAR(36)
 * needed on SQLite, and the two original indexes only. The current {@code createTables} must keep every row, add the
 * name_lower column and its index, backfill the lower-case names, record the migration, and run again without change.
 */
public class OldSchemaUpgradeSqliteTest {
    private static final Logger LOGGER = Logger.getLogger("OldSchemaUpgradeSqliteTest");
    private static final String ALICE = "11111111-1111-1111-1111-111111111111";
    private static final String BOB = "22222222-2222-2222-2222-222222222222";
    private static final String CLAN = "33333333-3333-3333-3333-333333333333";

    private final DatabaseExecutor executor = new DatabaseExecutor();
    private File dir;
    private File dbFile;
    private DatabaseProvider provider;

    @Before
    public void writeOldSchema() throws Exception {
        File base = new File("target");
        base.mkdirs();
        dir = Files.createTempDirectory(base.toPath(), "old-schema-").toFile();
        dbFile = new File(dir, "old.db");
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
                Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE TABLE " + t.getPlayers() + " (" +
                    "player_id CHAR(36) NOT NULL PRIMARY KEY," +
                    "faction_id CHAR(36) NULL," +
                    "join_date TIMESTAMP NULL," +
                    "last_active TIMESTAMP NULL," +
                    "kills INT NOT NULL DEFAULT 0," +
                    "deaths INT NOT NULL DEFAULT 0," +
                    "power DOUBLE NOT NULL DEFAULT 1," +
                    "max_power INT NOT NULL DEFAULT 10," +
                    "name VARCHAR(16) NULL)");
            stmt.executeUpdate("CREATE INDEX idx_players_faction_id ON " + t.getPlayers() + " (faction_id)");
            stmt.executeUpdate("CREATE INDEX idx_players_name ON " + t.getPlayers() + " (name)");
            stmt.executeUpdate("CREATE TABLE " + t.getFactions() + " (" +
                    "faction_id CHAR(36) PRIMARY KEY," +
                    "owner_id CHAR(36) NOT NULL," +
                    "display_name VARCHAR(64) NOT NULL," +
                    "home VARCHAR(255)," +
                    "name VARCHAR(16) UNIQUE," +
                    "balance DOUBLE," +
                    "kills INT," +
                    "events_won INT," +
                    "friendly_fire BOOLEAN," +
                    "open BOOLEAN," +
                    "creation_date TIMESTAMP," +
                    "announcement TEXT," +
                    "discord VARCHAR(255))");
            stmt.executeUpdate("INSERT INTO " + t.getFactions() + " (faction_id, owner_id, display_name, name, balance, kills,"
                    + " events_won, friendly_fire, open) VALUES ('" + CLAN + "', '" + ALICE + "', 'Alpha Team', 'alpha team',"
                    + " 12.5, 7, 0, 0, 1)");
            stmt.executeUpdate("INSERT INTO " + t.getPlayers() + " (player_id, faction_id, kills, deaths, power, max_power,"
                    + " name) VALUES ('" + ALICE + "', '" + CLAN + "', 3, 1, 4.5, 10, 'Alice')");
            stmt.executeUpdate("INSERT INTO " + t.getPlayers() + " (player_id, faction_id, kills, deaths, power, max_power,"
                    + " name) VALUES ('" + BOB + "', NULL, 0, 2, 1.0, 10, 'BoB')");
        }
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "old.db"), executor, LOGGER);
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

    private int count(String sql, Object... params) {
        final int[] total = { 0 };
        provider.executeSelectQuery(sql, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                if (rows.next()) {
                    total[0] = rows.getInt(1);
                }
            }
        }, params);
        return total[0];
    }

    private String text(String sql, Object... params) {
        final String[] value = { null };
        provider.executeSelectQuery(sql, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                if (rows.next()) {
                    value[0] = rows.getString(1);
                }
            }
        }, params);
        return value[0];
    }

    @Test
    public void upgradeKeepsEveryRowAndAddsTheNameLowerColumnAndIndex() {
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        provider.createTables();

        assertEquals("both players survive", 2, count("SELECT COUNT(*) FROM " + t.getPlayers()));
        assertEquals("both clans survive", 1, count("SELECT COUNT(*) FROM " + t.getFactions()));
        assertEquals("kills kept", 3, count("SELECT kills FROM " + t.getPlayers() + " WHERE player_id = ?", ALICE));
        assertEquals("membership kept", 1,
                count("SELECT COUNT(*) FROM " + t.getPlayers() + " WHERE player_id = ? AND faction_id = ?", ALICE, CLAN));
        assertEquals("clan name kept", "Alpha Team",
                text("SELECT display_name FROM " + t.getFactions() + " WHERE faction_id = ?", CLAN));

        assertEquals("name_lower column added and backfilled from the mixed-case name", "bob",
                text("SELECT " + FactionPlayerDAO.NAME_LOWER_COLUMN + " FROM " + t.getPlayers() + " WHERE player_id = ?",
                        BOB));
        assertEquals("alice", text("SELECT " + FactionPlayerDAO.NAME_LOWER_COLUMN + " FROM " + t.getPlayers()
                + " WHERE player_id = ?", ALICE));

        assertEquals("name_lower index created", 1, count(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = ?", nameLowerIndex()));
        assertEquals("original faction index kept", 1, count(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'idx_players_faction_id'"));
        assertEquals("migration recorded", 1, count(
                "SELECT COUNT(*) FROM " + t.getSchemaMigrations() + " WHERE migration_id = ?",
                "2026_12_03_player_name_lower_v1"));
    }

    @Test
    public void secondRunOfTheUpgradeChangesNothing() {
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        provider.createTables();
        provider.createTables();

        assertEquals(2, count("SELECT COUNT(*) FROM " + t.getPlayers()));
        assertEquals("bob", text("SELECT " + FactionPlayerDAO.NAME_LOWER_COLUMN + " FROM " + t.getPlayers()
                + " WHERE player_id = ?", BOB));
        assertTrue("the name_lower index exists exactly once", count(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = ?",
                nameLowerIndex()) == 1);
    }

    /** The index is created under the configured table prefix, so the name comes from {@link SqlIndexes}. */
    private static String nameLowerIndex() {
        return SqlIndexes.name(MineClans.getSqlTableNames(), FactionPlayerDAO.NAME_LOWER_INDEX);
    }
}
