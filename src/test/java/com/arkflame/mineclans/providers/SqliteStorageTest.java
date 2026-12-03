package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionJoinRecord;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.dialect.MySqlDialect;
import com.arkflame.mineclans.providers.dialect.SqliteDialect;
import com.arkflame.mineclans.services.UpgradeType;

public class SqliteStorageTest {
    private File tempDir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;

    @Before
    public void setUp() {
        tempDir = new File("target/sqlite-test-" + UUID.randomUUID());
        assertTrue(tempDir.mkdirs() || tempDir.isDirectory());
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(tempDir, "test.db"), executor,
                Logger.getLogger("MineClansTest"));
        assertTrue(provider.isConnected());
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
        }
        if (executor != null) {
            executor.shutdown();
        }
        deleteRecursively(tempDir);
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

    private Faction newFaction(String name) {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Faction faction = new Faction(id, owner, name, name);
        faction.setBalance(0);
        return faction;
    }

    @Test
    public void factionFeatureSettingsUpsertAndDeleteWithTheirFaction() {
        Faction faction = newFaction("alpha");
        UUID id = faction.getId();
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        assertTrue(provider.getFactionDAO().setFeature(id, "description", "text", "Before"));
        assertTrue(provider.getFactionDAO().setFeature(id, "description", "text", "After"));
        assertTrue(provider.getFactionDAO().setFeature(id, "warps", "north", "world,1,2,3,4,5,local"));
        assertEquals("After", provider.getFactionDAO().getFeatures(id, "description").get("text"));
        assertEquals(1, provider.getFactionDAO().getFeatures(id, "warps").size());
        provider.getFactionDAO().removeFaction(id);
        assertTrue(provider.getFactionDAO().getFeatures(id, "warps").isEmpty());
        assertFalse(provider.getFactionDAO().setFeature(id, "description", "text", "No clan"));
    }

    @Test
    public void inviteExpiryMigrationPreservesLegacyRowsAndCanRunTwice() throws Exception {
        UUID faction = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        provider.executeUpdateQuery("DROP TABLE mineclans_invited");
        provider.executeUpdateQuery("CREATE TABLE mineclans_invited (faction_id CHAR(36) NOT NULL,"
                + " member_id CHAR(36) NOT NULL, PRIMARY KEY (faction_id, member_id))");
        provider.executeUpdateQuery("INSERT INTO mineclans_invited VALUES (?, ?)", faction, member);
        provider.executeUpdateQuery("DELETE FROM " + MineClans.getSqlTableNames().getSchemaMigrations()
                + " WHERE migration_id = ?", "2026_12_03_invite_expiry_v1");
        DatabaseMigrationRunner runner = new DatabaseMigrationRunner(provider, Logger.getLogger("MineClansTest"));
        runner.migrateInviteExpiry();
        runner.migrateInviteExpiry();
        assertEquals(Long.valueOf(0), provider.getInvitedDAO().getActiveInvites(faction).get(member));
    }

    @Test
    public void expiredInvitesAreExcludedFromBothSidesAndCanBeRenewed() {
        UUID faction = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        provider.getInvitedDAO().addInvitedMember(faction, member, 1);
        assertFalse(provider.getInvitedDAO().isMemberInvited(faction, member));
        assertTrue(provider.getInvitedDAO().getInvitingFactions(member).isEmpty());
        assertTrue(provider.getInvitedDAO().getActiveInvites(faction).isEmpty());
        provider.getInvitedDAO().addInvitedMember(faction, member, Long.MAX_VALUE);
        assertTrue(provider.getInvitedDAO().isMemberInvited(faction, member));
        assertTrue(provider.getInvitedDAO().getInvitingFactions(member).contains(faction));
        assertEquals(Long.valueOf(Long.MAX_VALUE), provider.getInvitedDAO().getActiveInvites(faction).get(member));
    }

    @Test
    public void leaderboardBreaksTiesConsistentlyAndExcludesDeletedFactions() {
        Faction first = new Faction(new UUID(0, 1), UUID.randomUUID(), "first", "First");
        Faction second = new Faction(new UUID(0, 2), UUID.randomUUID(), "second", "Second");
        provider.getFactionDAO().insertOrUpdateFaction(second);
        provider.getFactionDAO().insertOrUpdateFaction(first);
        provider.getScoreDAO().updateFactionScore(second.getId(), 10);
        provider.getScoreDAO().updateFactionScore(first.getId(), 10);
        provider.getScoreDAO().updateFactionScore(UUID.randomUUID(), 100);
        assertEquals("first", provider.getScoreDAO().getTop(1, 0).get(0)[0]);
        assertEquals("second", provider.getScoreDAO().getTop(1, 1).get(0)[0]);
        assertTrue(provider.getScoreDAO().getTop(1, 2).isEmpty());
    }

    @Test
    public void factionUpsertUpdatesExistingRow() {
        UUID id = UUID.randomUUID();
        Faction faction = new Faction(id, UUID.randomUUID(), "alpha", "Alpha");
        faction.setBalance(10.0);
        provider.getFactionDAO().insertOrUpdateFaction(faction);

        faction.setName("beta");
        faction.setBalance(250.5);
        provider.getFactionDAO().insertOrUpdateFaction(faction);

        Faction loaded = new Faction(id);
        assertTrue(provider.getFactionDAO().getFactionById(id, loaded));
        assertEquals("beta", loaded.getName());
        assertEquals(250.5, loaded.getBalance(), 0.0001);
    }

    @Test
    public void upgradeLevelsPersistAndRejectStalePurchases() {
        Faction faction = newFaction("upgrades");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID id = faction.getId();
        UpgradeType type = UpgradeType.CHEST_PAGES;
        assertFalse(provider.getUpgradeDAO().advance(id, UUID.randomUUID(), type, 0));
        assertTrue(provider.getUpgradeDAO().advance(id, faction.getOwner(), type, 0));
        assertFalse(provider.getUpgradeDAO().advance(id, faction.getOwner(), type, 0));
        assertTrue(provider.getUpgradeDAO().advance(id, faction.getOwner(), type, 1));
        Faction loaded = new Faction(id);
        assertTrue(provider.getFactionDAO().getFactionById(id, loaded));
        assertEquals(2, loaded.getUpgradeLevel(type));
        assertEquals(0, loaded.getUpgradeLevel(UpgradeType.POWER_CAP));
    }

    @Test
    public void chestPagesPreserveLegacyPageAndKeepExtraPagesSeparate() {
        UUID id = UUID.randomUUID();
        provider.getChestDAO().saveFactionChest(id, "legacy");
        provider.getChestDAO().savePage(id, 1, "second");
        provider.getChestDAO().savePage(id, 2, "third");
        provider.getChestDAO().savePage(id, 1, "second update");
        assertEquals("legacy", provider.getChestDAO().loadPages(id).get(0));
        assertEquals("second update", provider.getChestDAO().loadPages(id).get(1));
        assertEquals("third", provider.getChestDAO().loadPages(id).get(2));
        provider.getChestDAO().deleteFactionChest(id);
        assertTrue(provider.getChestDAO().loadPages(id).isEmpty());
    }

    @Test
    public void memberInsertRespectsCap() {
        Faction faction = newFaction("membercap");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID id = faction.getId();
        assertTrue(provider.getMemberDAO().addMemberBelowCap(id, faction.getOwner(), 1));
        assertFalse(provider.getMemberDAO().addMemberBelowCap(id, UUID.randomUUID(), 1));
        assertTrue(provider.getMemberDAO().addMemberBelowCap(id, UUID.randomUUID(), 2));
        assertEquals(2, provider.getMemberDAO().getMembers(id).size());
    }

    @Test
    public void factionPlayerUpsertUpdatesExistingRow() {
        UUID playerId = UUID.randomUUID();
        FactionPlayer player = new FactionPlayer(playerId);
        player.setName("Steve");
        player.setKills(3);
        player.setJoinDate(new Date(1_700_000_000_000L));
        player.setMaxPower(12);
        player.setPower(4.0);
        provider.getFactionPlayerDAO().insertOrUpdatePlayer(player);

        player.setName("Alex");
        player.setKills(9);
        provider.getFactionPlayerDAO().insertOrUpdatePlayer(player);

        FactionPlayer loaded = provider.getFactionPlayerDAO().getPlayerById(playerId, new FactionPlayer(playerId));
        assertEquals("Alex", loaded.getName());
        assertEquals(9, loaded.getKills());
        assertEquals(4.0, loaded.getPower(), 0.0001);
        assertEquals(12, loaded.getMaxPower(), 0.0001);
        assertNotNull(loaded.getJoinDate());
        assertNull(loaded.getFaction());
    }

    @Test
    public void memberUpsertKeepsSingleRow() {
        UUID factionId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        provider.getMemberDAO().addMember(factionId, memberId);
        provider.getMemberDAO().addMember(factionId, memberId);
        assertEquals(1, provider.getMemberDAO().getMembers(factionId).size());
    }

    @Test
    public void invitedSupportsMultipleMembersPerFaction() {
        UUID factionId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        provider.getInvitedDAO().addInvitedMember(factionId, first);
        provider.getInvitedDAO().addInvitedMember(factionId, second);
        assertEquals(2, provider.getInvitedDAO().getInvitedMembers(factionId).size());
    }

    @Test
    public void rankUpsertUpdatesRank() {
        UUID playerId = UUID.randomUUID();
        provider.getRanksDAO().setRank(playerId, Rank.LEADER);
        provider.getRanksDAO().setRank(playerId, Rank.RECRUIT);
        assertEquals(Rank.RECRUIT, provider.getRanksDAO().getRank(playerId));
    }

    @Test
    public void relationUpsertUpdatesRelation() {
        UUID factionId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        provider.getRelationsDAO().insertOrUpdateRelation(factionId, targetId, "ALLY");
        provider.getRelationsDAO().insertOrUpdateRelation(factionId, targetId, "ENEMY");

        java.util.Collection<Relation> relations = provider.getRelationsDAO().getRelationsByFactionId(factionId);
        assertEquals(1, relations.size());
        assertEquals(RelationType.ENEMY, relations.iterator().next().getRelationType());
    }

    @Test
    public void scoreUpsertUpdatesScoreAndPosition() {
        UUID factionId = UUID.randomUUID();
        provider.getScoreDAO().updateFactionScore(factionId, 10.5);
        provider.getScoreDAO().updateFactionScore(factionId, 42.0);

        assertEquals(42.0, provider.getScoreDAO().getFactionScore(factionId), 0.0001);
        assertEquals(factionId, provider.getScoreDAO().getFactionIdByPosition(1));
    }

    @Test
    public void claimedChunksRoundTrip() {
        Faction faction = newFaction("chunky");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID factionId = faction.getId();

        provider.getClaimedChunksDAO().claimChunk(factionId, 5, 6, "world", "server");
        provider.getClaimedChunksDAO().claimChunk(factionId, 5, 6, "world", "server");
        assertEquals(1, provider.getClaimedChunksDAO().getClaimedChunkCount(factionId));

        ChunkCoordinate owner = provider.getClaimedChunksDAO().getChunkOwner(5, 6, "world", "server");
        assertNotNull(owner);
        assertEquals("world", owner.getWorldName());
        assertEquals("server", owner.getServerName());

        provider.getClaimedChunksDAO().unclaimChunk(5, 6, "world", "server");
        assertEquals(0, provider.getClaimedChunksDAO().getClaimedChunkCount(factionId));
    }

    @Test
    public void joinHistoryRecordsEntry() {
        UUID factionId = UUID.randomUUID();
        provider.getFactionJoinHistoryDAO().recordJoin(UUID.randomUUID(), factionId, UUID.randomUUID(),
                "Steve", "server");
        List<FactionJoinRecord> records = provider.getFactionJoinHistoryDAO().getRecentJoins(factionId, 10);
        assertEquals(1, records.size());
    }

    @Test
    public void markerPreferenceToggles() {
        UUID playerId = UUID.randomUUID();
        provider.getMarkerPreferenceDAO().setPreference(playerId, "home", true);
        assertEquals(Boolean.TRUE, provider.getMarkerPreferenceDAO().getPreference(playerId, "home"));
        provider.getMarkerPreferenceDAO().setPreference(playerId, "home", false);
        assertEquals(Boolean.FALSE, provider.getMarkerPreferenceDAO().getPreference(playerId, "home"));
    }

    @Test
    public void databaseExecutorThreadDoesNotWarn() {
        long before = provider.getMainThreadWarningCount();
        executor.run(() -> provider.executeSelectQuery("SELECT 1",
                new com.arkflame.mineclans.providers.processors.ResultSetProcessor() {
                    @Override
                    public void run(java.sql.ResultSet resultSet) {
                    }
                })).join();
        assertEquals(before, provider.getMainThreadWarningCount());
    }

    @Test
    public void createTablesIsIdempotent() {
        provider.createTables();
        provider.createTables();
        assertTrue(provider.isConnected());
    }

    @Test
    public void dialectAndSettingsSql() {
        assertTrue(new MySqlDialect().upsertClause("faction_id", "balance")
                .contains("ON DUPLICATE KEY UPDATE"));
        assertTrue(new SqliteDialect().upsertClause("faction_id", "balance").contains("ON CONFLICT"));
        assertEquals(", INDEX idx_score (score)", new MySqlDialect().inlineIndexes("idx_score (score)"));
        assertEquals("", new SqliteDialect().inlineIndexes("idx_score (score)"));
        assertTrue(DatabaseSettings.mysql("localhost", 3306, "mineclans", "root", "", false, 10)
                .getJdbcUrl().startsWith("jdbc:mysql://"));
        assertFalse(DatabaseSettings.sqlite(tempDir, "x.db").getType().isMySql());
    }
}
