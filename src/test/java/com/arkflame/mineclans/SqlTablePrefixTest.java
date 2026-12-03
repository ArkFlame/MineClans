package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.models.RelationRequest;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.daos.sql.ChestDAO;
import com.arkflame.mineclans.providers.daos.sql.ClaimedChunksDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.daos.sql.MemberDAO;
import com.arkflame.mineclans.providers.daos.sql.RanksDAO;
import com.arkflame.mineclans.providers.daos.sql.RelationsDAO;
import com.arkflame.mineclans.providers.daos.sql.ScoreDAO;

/**
 * Runs every table-backed DAO against a SQLite database that uses a custom table prefix, so a hardcoded
 * {@code mineclans_*} name would fail here. Table names are read when the DAOs are constructed, so the prefix
 * is configured before the provider is created and restored afterwards.
 */
public class SqlTablePrefixTest {
    private static final Logger LOGGER = Logger.getLogger("MineClansPrefixTest");
    private static final String PREFIX = "pk_test";
    private static final String NAME_LOWER_MIGRATION = "2026_12_03_player_name_lower_v1";

    private DatabaseExecutor executor;
    private File dir;
    private DatabaseProvider provider;

    @Before
    public void setUp() {
        MineClans.configureSqlTableNames(PREFIX);
        executor = new DatabaseExecutor();
        dir = new File("target/sql-prefix-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
            provider = null;
        }
        executor.shutdown();
        MineClans.configureSqlTableNames(MineClans.DEFAULT_SQL_TABLE_PREFIX);
        deleteRecursively(dir);
    }

    @Test
    public void everyTableDaoRoundTripsUnderCustomPrefix() throws Exception {
        provider = open();
        assertTrue(provider.isConnected());
        assertEquals(0, scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name LIKE 'mineclans%'"));
        assertTrue(scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name LIKE 'pk\\_test\\_%' ESCAPE '\\'") >= 10);

        UUID f1 = UUID.randomUUID();
        UUID f2 = UUID.randomUUID();
        UUID m1 = UUID.randomUUID();
        UUID m2 = UUID.randomUUID();
        UUID m3 = UUID.randomUUID();
        insertFaction(f1, "alpha");
        insertFaction(f2, "bravo");

        // Members
        MemberDAO members = provider.getMemberDAO();
        members.addMember(f1, m1);
        members.addMember(f1, m2);
        assertEquals(2, members.getMembers(f1).size());
        assertEquals(2, members.membersByFaction().get(f1).size());
        assertFalse(members.addMemberBelowCap(f1, m3, 2));
        assertTrue(members.addMemberBelowCap(f1, m3, 3));
        members.removeMember(f1, m2);
        assertEquals(2, members.getMembers(f1).size());

        // Relations and relation requests
        RelationsDAO relations = provider.getRelationsDAO();
        relations.insertRelation(f1, f2, "ENEMY");
        relations.insertOrUpdateRelation(f1, f2, "TRUCE");
        Collection<Relation> rels = relations.getRelationsByFactionId(f1);
        assertEquals(1, rels.size());
        assertEquals(RelationType.TRUCE, rels.iterator().next().getRelationType());
        relations.createRequest(f2, f1, "ENEMY", 1234L);
        RelationRequest request = relations.getRequest(f2, f1);
        assertNotNull(request);
        assertEquals(1234L, request.getCreatedAt());
        assertEquals(1, relations.getRequestsByTargetId(f1).size());
        relations.deleteRequest(f2, f1);
        assertNull(relations.getRequest(f2, f1));
        relations.createRequest(f2, f1, "TRUCE", 99L);
        relations.removeRelationsById(f1);
        assertTrue(relations.getRelationsByFactionId(f1).isEmpty());
        assertNull(relations.getRequest(f2, f1));
        relations.insertRelation(f2, f1, "ENEMY");
        relations.removeRelationById(f2, f1);
        assertTrue(relations.getRelationsByFactionId(f2).isEmpty());

        // Ranks
        RanksDAO ranks = provider.getRanksDAO();
        ranks.setRank(m1, Rank.MODERATOR);
        ranks.setRank(m3, Rank.LEADER);
        assertEquals(Rank.MODERATOR, ranks.getRank(m1));
        assertEquals(2, ranks.getAllRanks().size());
        ranks.setRank(m1, Rank.MEMBER);
        assertEquals(Rank.MEMBER, ranks.getRank(m1));
        ranks.deleteRank(m1);
        assertNull(ranks.getRank(m1));
        ranks.deleteRanksByFaction(f1);
        assertNull(ranks.getRank(m3));

        // Score and positions (joins factions, players and members)
        ScoreDAO score = provider.getScoreDAO();
        score.updateFactionScore(f1, 10.0);
        score.updateFactionScore(f2, 20.0);
        assertEquals(10.0, score.getFactionScore(f1).doubleValue(), 0.0001);
        assertEquals(1, score.getFactionPosition(f2));
        assertEquals(2, score.getFactionPosition(f1));
        assertEquals(f2, score.getFactionIdByPosition(1));
        List<String[]> top = score.getTop(10, 0);
        assertEquals("bravo", top.get(0)[0]);
        assertEquals(2, score.getTop("power", 10, 0).size());
        score.removeFaction(f2);
        assertNull(score.getFactionScore(f2));

        // Claimed chunks
        ClaimedChunksDAO chunks = provider.getClaimedChunksDAO();
        chunks.claimChunk(f1, 4, 5, "world", "survival");
        ChunkCoordinate owner = chunks.getChunkOwner(4, 5, "world", "survival");
        assertNotNull(owner);
        assertEquals(f1, owner.getFactionId());
        assertEquals(1, chunks.getClaimedChunkCount(f1));
        assertEquals(1, chunks.getClaimedChunks(f1).size());
        assertTrue(chunks.getAllClaimedChunks().containsKey(f1));
        chunks.unclaimChunk(4, 5, "world", "survival");
        assertNull(chunks.getChunkOwner(4, 5, "world", "survival"));
        chunks.claimChunk(f1, 7, 8, "world", "survival");
        chunks.unclaimAllChunks(f1);
        assertEquals(0, chunks.getClaimedChunkCount(f1));

        // Chests and chest pages
        ChestDAO chests = provider.getChestDAO();
        chests.saveFactionChest(f1, "page0");
        chests.savePage(f1, 1, "page1");
        Map<Integer, String> pages = chests.loadPages(f1);
        assertEquals("page0", pages.get(0));
        assertEquals("page1", pages.get(1));
        chests.deleteFactionChest(f1);
        assertTrue(chests.loadPages(f1).isEmpty());

        // Faction players (case-insensitive name lookup)
        FactionPlayerDAO players = provider.getFactionPlayerDAO();
        UUID p1 = UUID.randomUUID();
        FactionPlayer alice = new FactionPlayer(p1);
        alice.setName("Alice");
        players.insertOrUpdatePlayer(alice);
        assertEquals("Alice", players.getPlayerByName("ALICE", new FactionPlayer(UUID.randomUUID())).getName());
        players.updateName(p1, "Bob");
        assertNull(players.getPlayerByName("alice", new FactionPlayer(UUID.randomUUID())).getName());
        assertEquals("Bob", players.getPlayerByName("bOB", new FactionPlayer(UUID.randomUUID())).getName());
        UUID p2 = UUID.randomUUID();
        FactionPlayer carol = new FactionPlayer(p2);
        carol.setName("Carol");
        assertEquals(1, players.insertPlayerIfAbsent(carol));
        assertEquals(0, players.insertPlayerIfAbsent(carol));
        assertEquals("Carol", players.getPlayerById(p2, new FactionPlayer(UUID.randomUUID())).getName());
        assertEquals("Carol", players.getPlayerByName("carol", new FactionPlayer(UUID.randomUUID())).getName());
        players.deletePlayer(p1);
        assertNull(players.getPlayerByName("bob", new FactionPlayer(UUID.randomUUID())).getName());

        assertEquals(0, scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name LIKE 'mineclans%'"));
    }

    /**
     * Simulates a database created before name_lower existed. The first open adds and backfills the column,
     * a second open with the migration marker still present is a no-op, and a third open with the marker
     * removed re-runs the migration body and must still leave one consistent row.
     */
    @Test
    public void playerNameLowerMigrationBackfillsLegacyRowsAndIsIdempotent() throws Exception {
        String players = PREFIX + "_players";
        UUID legacyId = UUID.randomUUID();
        File dbFile = new File(dir, "test.db");
        try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
                Statement st = raw.createStatement()) {
            st.executeUpdate("CREATE TABLE " + players + " ("
                    + "player_id CHAR(36) NOT NULL PRIMARY KEY,"
                    + "faction_id CHAR(36) NULL,"
                    + "join_date TIMESTAMP NULL,"
                    + "last_active TIMESTAMP NULL,"
                    + "kills INT NOT NULL DEFAULT 0,"
                    + "deaths INT NOT NULL DEFAULT 0,"
                    + "power DOUBLE NOT NULL DEFAULT 1,"
                    + "max_power INT NOT NULL DEFAULT 10,"
                    + "name VARCHAR(16) NULL)");
            st.executeUpdate("INSERT INTO " + players + " (player_id, name) VALUES ('" + legacyId + "', 'Dave')");
        }

        // First open: column added, index created, row backfilled.
        provider = open();
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = '" + players
                + "' AND sql LIKE '%name_lower%'"));
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = '" + PREFIX
                + "_idx_players_name_lower'"));
        assertEquals("dave", scalarString("SELECT name_lower FROM " + players + " WHERE player_id = ?", legacyId.toString()));
        assertEquals("Dave", provider.getFactionPlayerDAO()
                .getPlayerByName("DAVE", new FactionPlayer(UUID.randomUUID())).getName());
        provider.close();
        provider = null;

        // Second open: the recorded marker makes the migration a no-op.
        provider = open();
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM " + PREFIX + "_schema_migrations WHERE migration_id = '"
                + NAME_LOWER_MIGRATION + "'"));
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM " + players));
        assertEquals("dave", scalarString("SELECT name_lower FROM " + players + " WHERE player_id = ?", legacyId.toString()));
        provider.close();
        provider = null;

        // Third open with the marker removed: the migration body runs again over an already migrated table.
        try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
                Statement st = raw.createStatement()) {
            st.executeUpdate("DELETE FROM " + PREFIX + "_schema_migrations WHERE migration_id = '" + NAME_LOWER_MIGRATION + "'");
        }
        provider = open();
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM " + PREFIX + "_schema_migrations WHERE migration_id = '"
                + NAME_LOWER_MIGRATION + "'"));
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM " + players));
        assertEquals(1, scalarInt("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = '" + PREFIX
                + "_idx_players_name_lower'"));
        assertEquals("Dave", provider.getFactionPlayerDAO()
                .getPlayerByName("dave", new FactionPlayer(UUID.randomUUID())).getName());
    }

    private DatabaseProvider open() {
        return new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
    }

    private void insertFaction(UUID factionId, String name) {
        provider.executeUpdateQuery("INSERT INTO " + PREFIX + "_factions (faction_id, owner_id, display_name, name, friendly_fire, open) "
                + "VALUES (?, ?, ?, ?, ?, ?)", factionId.toString(), UUID.randomUUID().toString(), name, name, false, true);
    }

    private int scalarInt(String sql) throws SQLException {
        try (Connection c = provider.getConnection();
                Statement st = c.createStatement();
                ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }

    private String scalarString(String sql, String param) throws SQLException {
        try (Connection c = provider.getConnection();
                PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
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
