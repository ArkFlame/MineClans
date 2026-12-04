package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.api.results.OpenChestResult.OpenChestResultType;
import com.arkflame.mineclans.api.results.TransferResult.TransferResultState;
import com.arkflame.mineclans.api.results.KickResult.KickResultType;
import com.arkflame.mineclans.api.results.UninviteResult.UninviteResultState;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionJoinRecord;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.providers.dialect.MySqlDialect;
import com.arkflame.mineclans.providers.daos.sql.BankLogDAO;
import com.arkflame.mineclans.providers.daos.sql.ClanProgressDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.features.RejoinCooldownFeature;
import com.arkflame.mineclans.providers.daos.sql.SchemaMigrationDAO;
import com.arkflame.mineclans.providers.dialect.SqliteDialect;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.providers.redis.RedisProvider;
import com.arkflame.mineclans.services.DisbandTombstones;
import com.arkflame.mineclans.services.UpgradeRefund;
import com.arkflame.mineclans.services.UpgradeType;

public class SqliteStorageTest {
    private static final Logger LOGGER = Logger.getLogger("MineClansTest");
    /** Migrated once per class; each test copies these files instead of re-running the schema DDL. */
    private static File templateDir;
    private static DatabaseExecutor executor;

    private File tempDir;
    private DatabaseProvider provider;

    @BeforeClass
    public static void migrateTemplateDatabase() {
        templateDir = newDirectory("target/sqlite-template-");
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
        tempDir = newDirectory("target/sqlite-test-");
        copyFiles(templateDir, tempDir);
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

    private static File newDirectory(String prefix) {
        File dir = new File(prefix + UUID.randomUUID());
        assertTrue(dir.mkdirs() || dir.isDirectory());
        return dir;
    }

    /** Copies every file, including any WAL/SHM sidecar, so the copy is a complete migrated database. */
    private static void copyFiles(File from, File to) throws IOException {
        File[] children = from.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isFile()) {
                Files.copy(child.toPath(), new File(to, child.getName()).toPath());
            }
        }
    }

    private boolean hasColumn(String table, String column) throws SQLException {
        try (Connection conn = provider.getConnection();
                ResultSet rs = conn.getMetaData().getColumns(null, null, table, column)) {
            return rs.next();
        }
    }

    private boolean hasIndex(String table, String index) throws SQLException {
        try (Connection conn = provider.getConnection();
                ResultSet rs = conn.getMetaData().getIndexInfo(null, null, table, false, false)) {
            while (rs.next()) {
                if (index.equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                    return true;
                }
            }
            return false;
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

    private Faction newFaction(String name) {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Faction faction = new Faction(id, owner, name, name);
        faction.setBalance(0);
        return faction;
    }

    /**
     * Clan names are matched without regard to case: FactionManager lowercases the name before it loads a clan, so the
     * stored "Alpha" must still be found from "alpha". SQLite compares text case-sensitively unless the query folds case.
     */
    @Test
    public void factionLookupByNameIgnoresCaseOnSqlite() {
        Faction faction = newFaction("Alpha");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        assertTrue(provider.getFactionDAO().getFactionByName("alpha", new Faction(UUID.randomUUID())));
        assertTrue(provider.getFactionDAO().getFactionByName("Alpha", new Faction(UUID.randomUUID())));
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
        String invited = MineClans.getSqlTableNames().getInvited();
        provider.executeUpdateQuery("DROP TABLE " + invited);
        provider.executeUpdateQuery("CREATE TABLE " + invited + " (faction_id CHAR(36) NOT NULL,"
                + " member_id CHAR(36) NOT NULL, PRIMARY KEY (faction_id, member_id))");
        provider.executeUpdateQuery("INSERT INTO " + invited + " VALUES (?, ?)", faction, member);
        provider.executeUpdateQuery("DELETE FROM " + MineClans.getSqlTableNames().getSchemaMigrations()
                + " WHERE migration_id = ?", "2026_12_03_invite_expiry_v1");
        DatabaseMigrationRunner runner = new DatabaseMigrationRunner(provider, LOGGER);
        runner.migrateInviteExpiry();
        runner.migrateInviteExpiry();
        assertEquals(Long.valueOf(0), provider.getInvitedDAO().getActiveInvites(faction).get(member));
    }

    @Test
    public void inviteExpiryMigrationAltersTheTableItIsGiven() throws Exception {
        String legacy = MineClans.getSqlTableNames().getInvited() + "_legacy";
        UUID faction = UUID.randomUUID();
        provider.executeUpdateQuery("CREATE TABLE " + legacy + " (faction_id CHAR(36) NOT NULL,"
                + " member_id CHAR(36) NOT NULL, PRIMARY KEY (faction_id, member_id))");
        provider.executeUpdateQuery("INSERT INTO " + legacy + " VALUES (?, ?)", faction, UUID.randomUUID());
        provider.executeUpdateQuery("DELETE FROM " + MineClans.getSqlTableNames().getSchemaMigrations()
                + " WHERE migration_id = ?", "2026_12_03_invite_expiry_v1");
        new DatabaseMigrationRunner(provider, LOGGER).migrateInviteExpiry(legacy);
        assertTrue(hasColumn(legacy, "expires_at"));
        AtomicReference<Long> expires = new AtomicReference<>();
        provider.executeSelectQuery("SELECT expires_at FROM " + legacy, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                assertTrue(rows.next());
                expires.set(rows.getLong(1));
            }
        });
        assertEquals(Long.valueOf(0), expires.get());
    }

    @Test
    public void hotPathIndexesAreCreatedAndRecreatedIdempotently() throws Exception {
        String members = MineClans.getSqlTableNames().getMembers();
        String chunks = MineClans.getSqlTableNames().getChunks();
        assertTrue(hasIndex(members, SqlIndexes.name(MineClans.getSqlTableNames(), "idx_members_member_id")));
        assertTrue(hasIndex(chunks, SqlIndexes.name(MineClans.getSqlTableNames(), "idx_chunks_location")));
        provider.executeUpdateQuery("DROP INDEX " + SqlIndexes.name(MineClans.getSqlTableNames(), "idx_members_member_id"));
        assertFalse(hasIndex(members, SqlIndexes.name(MineClans.getSqlTableNames(), "idx_members_member_id")));
        provider.executeUpdateQuery("DELETE FROM " + MineClans.getSqlTableNames().getSchemaMigrations()
                + " WHERE migration_id = ?", "2026_12_03_hot_path_indexes_v1");
        DatabaseMigrationRunner runner = new DatabaseMigrationRunner(provider, LOGGER);
        runner.migrateHotPathIndexes();
        runner.migrateHotPathIndexes();
        assertTrue(hasIndex(members, SqlIndexes.name(MineClans.getSqlTableNames(), "idx_members_member_id")));
        assertTrue(hasIndex(chunks, SqlIndexes.name(MineClans.getSqlTableNames(), "idx_chunks_location")));
        assertTrue(provider.isConnected());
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
    public void wildernessCanBeClaimedWithoutAnExistingOwner() {
        ClaimedChunks claimedChunks = new ClaimedChunks(provider.getClaimedChunksDAO()) {
            @Override
            public ChunkCoordinate getChunkAt(int x, int z, String world, String server) {
                return super.getChunkAt(x, z, world, "test");
            }
        };
        UUID factionId = UUID.randomUUID();
        Faction faction = new Faction(factionId) {
            @Override
            public int getClaimLimit() {
                return 1;
            }

            @Override
            public int getClaimedLandCount() {
                return 0;
            }
        };
        MineClansAPI api = new MineClansAPI(null, null, provider, null) {
            @Override
            public Faction getFaction(UUID id) {
                return factionId.equals(id) ? faction : null;
            }

            @Override
            public ClaimedChunks getClaimedChunks() {
                return claimedChunks;
            }
        };
        assertEquals(ClaimResult.SUCCESS, api.canBeClaimed(factionId, 0, 0, "world"));
    }

    @Test
    public void unclaimAllEvictsRemoteClaimsFromTheFactionIndex() throws Exception {
        Faction owner = newFaction("silver");
        provider.getFactionDAO().insertOrUpdateFaction(owner);
        UUID faction = owner.getId();
        provider.getClaimedChunksDAO().claimChunk(faction, 1, 2, "world", "remote");
        ClaimedChunks claims = new ClaimedChunks(provider.getClaimedChunksDAO(), true, inlineClaimHost());
        assertEquals(1, claims.getClaimedChunkCount(faction));
        claims.unclaimAllChunks(faction);
        assertEquals(0, claims.getClaimedChunkCount(faction));
        claims.whenPersisted().get(5, TimeUnit.SECONDS);
        assertTrue(provider.getClaimedChunksDAO().getClaimedChunks(faction).isEmpty());
    }

    /** Runs claim-row writes on the calling thread; there is no plugin in these tests. */
    private static ClaimedChunks.Host inlineClaimHost() {
        DisbandTombstones tombstones = new DisbandTombstones();
        return new ClaimedChunks.Host() {
            @Override
            public String localServerId() {
                return "local";
            }

            @Override
            public DisbandTombstones tombstones() {
                return tombstones;
            }

            @Override
            public CompletableFuture<Void> runDatabaseWrite(Runnable write) {
                CompletableFuture<Void> done = new CompletableFuture<>();
                try {
                    write.run();
                    done.complete(null);
                } catch (RuntimeException error) {
                    done.completeExceptionally(error);
                }
                return done;
            }

            @Override
            public void dynmapClaimed(ChunkCoordinate chunk, UUID factionId) {
            }

            @Override
            public void dynmapRemoved(int chunkX, int chunkZ, String worldName) {
            }

            @Override
            public void publishChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName,
                    boolean removed) {
            }

            @Override
            public void warn(String message, Throwable error) {
            }
        };
    }

    @Test
    public void repeatedJoinCannotReportANewMembership() {
        Faction faction = newFaction("silver");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID player = UUID.randomUUID();
        assertTrue(provider.getMemberDAO().addMemberBelowCap(faction.getId(), player, 2));
        assertFalse(provider.getMemberDAO().addMemberBelowCap(faction.getId(), player, 2));
        assertEquals(1, provider.getMemberDAO().getMembers(faction.getId()).size());
    }

    @Test
    public void chestRequiresALoadedFactionProfile() {
        MineClansAPI api = new MineClansAPI(null, null, provider, null) {
            @Override
            public FactionPlayer getFactionPlayer(Player ignored) {
                return null;
            }
        };
        assertEquals(OpenChestResultType.NOT_IN_FACTION, api.openChest(null).getResultType());
    }

    @Test
    public void ownerCannotLeaveWithAStaleRankOrTransferToThemself() {
        Faction faction = newFaction("silver");
        UUID owner = faction.getOwner();
        FactionPlayer profile = new FactionPlayer(owner) {
            @Override
            public Faction getFaction() {
                return faction;
            }
        };
        faction.getMembers().add(owner);
        faction.setRank(owner, Rank.RECRUIT);
        FactionPlayerManager players = new FactionPlayerManager(executor) {
            @Override
            public FactionPlayer getOrLoad(UUID id) {
                return profile;
            }

            @Override
            public FactionPlayer getOrLoad(String name) {
                return profile;
            }
        };
        MineClansAPI api = new MineClansAPI(null, players, provider, null);
        assertEquals(KickResultType.FACTION_OWNER, api.kick("owner").getState());
        assertEquals(TransferResultState.SAME_OWNER, api.transfer(playerWithId(owner), "owner").getState());
        faction.setOwner(UUID.randomUUID());
        assertEquals(KickResultType.LAST_MEMBER, api.kick("owner").getState());
        assertTrue(faction.isMember(owner));
    }

    @Test
    public void uninviteRemovesAndPublishesTheInviteesIdNotTheActorsId() {
        Faction faction = newFaction("silver");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID owner = faction.getOwner();
        UUID invitee = UUID.randomUUID();
        faction.setRank(owner, Rank.LEADER);
        faction.invitePlayer(invitee);
        provider.getInvitedDAO().addInvitedMember(faction.getId(), invitee);
        FactionManager factions = new FactionManager(executor);
        factions.cache(faction);
        FactionPlayer profile = new FactionPlayer(owner) {
            @Override
            public Faction getFaction() {
                return faction;
            }
        };
        FactionPlayerManager players = new FactionPlayerManager(executor) {
            @Override
            public FactionPlayer getOrLoad(UUID id) {
                return profile;
            }

            @Override
            public FactionPlayer getOrLoad(String name) {
                return new FactionPlayer(invitee);
            }
        };
        AtomicReference<UUID> published = new AtomicReference<>();
        RedisProvider redis = new RedisProvider(factions, players, new ConfigWrapper(null, new YamlConfiguration()),
                Logger.getLogger("MineClansTest")) {
            @Override
            public void uninvite(UUID factionId, UUID playerId) {
                published.set(playerId);
            }
        };
        MineClansAPI api = new MineClansAPI(factions, players, provider, redis);
        assertEquals(UninviteResultState.SUCCESS, api.uninvite(playerWithId(owner), "invitee").getState());
        assertFalse(faction.getInvited().contains(invitee));
        assertFalse(provider.getInvitedDAO().getInvitedMembers(faction.getId()).contains(invitee));
        assertEquals(invitee, published.get());
    }

    private static Player playerWithId(UUID id) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> method.getName().equals("getUniqueId") ? id : null);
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
    public void duplicateUpgradeRequestsCanOnlyAdvanceOneTier() {
        Faction faction = newFaction("upgrades");
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        UUID id = faction.getId();
        UpgradeType type = UpgradeType.CHEST_PAGES;
        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(
                () -> provider.getUpgradeDAO().advance(id, faction.getOwner(), type, 0));
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(
                () -> provider.getUpgradeDAO().advance(id, faction.getOwner(), type, 0));
        assertTrue(first.join() ^ second.join());
        assertEquals(Integer.valueOf(1), provider.getUpgradeDAO().load(id).get(type));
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
        player.setPower(4.75);
        provider.getFactionPlayerDAO().insertOrUpdatePlayer(player);

        player.setName("Alex");
        player.setKills(9);
        provider.getFactionPlayerDAO().insertOrUpdatePlayer(player);

        FactionPlayer loaded = provider.getFactionPlayerDAO().getPlayerById(playerId, new FactionPlayer(playerId));
        assertEquals("Alex", loaded.getName());
        assertEquals(9, loaded.getKills());
        assertEquals(4.75, loaded.getPower(), 0.0001);
        assertEquals(12, loaded.getMaxPower(), 0.0001);
        assertNotNull(loaded.getJoinDate());
        assertNull(loaded.getFaction());
    }

    @Test
    public void playerNameLookupIsCaseInsensitiveAndNeverCachesAnUnknownPlayer() {
        UUID id = UUID.randomUUID();
        FactionPlayer player = new FactionPlayer(id);
        player.setName("Steve");
        provider.getFactionPlayerDAO().insertOrUpdatePlayer(player);
        FactionPlayerManager manager = new FactionPlayerManager(executor) {
            @Override
            public FactionPlayer loadFactionPlayerFromDatabase(String name, FactionPlayer target) {
                return provider.getFactionPlayerDAO().getPlayerByName(name, target);
            }
        };
        assertNull(manager.getOrLoad("missing"));
        assertNull(manager.getIfCached("missing"));
        assertEquals(id, manager.getOrLoad("sTEVE").getPlayerId());
        assertEquals("Steve", manager.getIfCached("STEVE").getName());
        manager.clearFactionPlayers();
        assertNull(manager.getIfCached("Steve"));
        assertNull(manager.getIfCached(id));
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

    private static final String[] UPGRADE_MIGRATIONS = {
        "2026_12_03_faction_upgrades_v1", "2026_12_03_faction_features_v1", "2026_12_03_faction_quests_v1",
        "2026_12_03_faction_perks_v1", "2026_12_03_faction_progress_v1", "2026_12_03_faction_upgrade_refunds_v1"
    };

    @Test
    public void upgradeMigrationsRecordEveryTableAndRunTwice() {
        DatabaseMigrationRunner runner = new DatabaseMigrationRunner(provider, Logger.getLogger("MineClansTest"));
        runner.runMigrations();
        runner.runMigrations();
        SchemaMigrationDAO migrations = new SchemaMigrationDAO(provider,
                MineClans.getSqlTableNames().getSchemaMigrations());
        for (String id : UPGRADE_MIGRATIONS) {
            assertTrue(id, migrations.isMigrationApplied(id));
        }
        assertTrue(provider.isConnected());
    }

    @Test
    public void questProgressIsScopedByPeriodAndFaction() {
        UUID faction = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        provider.getQuestDAO().save(faction, "kills", "2026-12-03", 4, false, false);
        provider.getQuestDAO().save(faction, "kills", "2026-12-03", 7, true, false);
        provider.getQuestDAO().save(faction, "kills", "2026-12-04", 1, false, false);
        provider.getQuestDAO().save(other, "kills", "2026-12-03", 9, true, true);
        assertEquals(7, (int) provider.getQuestDAO().loadProgress(faction, "2026-12-03").get("kills"));
        assertEquals(1, (int) provider.getQuestDAO().loadProgress(faction, "2026-12-04").get("kills"));
        assertFalse(provider.getQuestDAO().loadClaimed(faction, "2026-12-03").get("kills"));
        assertTrue(provider.getQuestDAO().loadClaimed(other, "2026-12-03").get("kills"));
        provider.getQuestDAO().delete(faction);
        assertTrue(provider.getQuestDAO().loadProgress(faction, "2026-12-03").isEmpty());
        assertEquals(9, (int) provider.getQuestDAO().loadProgress(other, "2026-12-03").get("kills"));
    }

    @Test
    public void perkExpiryUpsertsAndDeletes() {
        UUID faction = UUID.randomUUID();
        provider.getPerkDAO().save(faction, "haste", 100L);
        provider.getPerkDAO().save(faction, "haste", 250L);
        assertEquals(250L, (long) provider.getPerkDAO().load(faction).get("haste"));
        provider.getPerkDAO().delete(faction);
        assertTrue(provider.getPerkDAO().load(faction).isEmpty());
    }

    @Test
    public void clanProgressRoundTripsAndDefaultsToZero() {
        UUID faction = UUID.randomUUID();
        assertEquals(0L, provider.getClanProgressDAO().load(faction).experience);
        provider.getClanProgressDAO().save(faction, 1234L, 3, 2);
        ClanProgressDAO.Progress progress = provider.getClanProgressDAO().load(faction);
        assertEquals(1234L, progress.experience);
        assertEquals(3, progress.level);
        assertEquals(2, progress.points);
    }

    @Test
    public void pendingUpgradeRefundsAreFoundByPlayerAndDeleted() {
        UUID player = UUID.randomUUID();
        UUID faction = UUID.randomUUID();
        UpgradeRefund refund = new UpgradeRefund("refund-1", player, faction,
                UpgradeRefund.Funds.values()[0], 12.5, "[]");
        provider.getUpgradeRefundDAO().insert(refund);
        List<UpgradeRefund> pending = provider.getUpgradeRefundDAO().pendingFor(player);
        assertEquals(1, pending.size());
        assertEquals(12.5, pending.get(0).money, 0.0001);
        provider.getUpgradeRefundDAO().delete(player, "refund-1");
        assertTrue(provider.getUpgradeRefundDAO().pendingFor(player).isEmpty());
    }

    @Test
    public void bankLogCountsPagesNewestFirstAndPrunes() {
        UUID faction = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        provider.getBankLogDAO().insert(faction, player, "older", "DEPOSIT", 10, 1000L);
        provider.getBankLogDAO().insert(faction, player, "newer", "WITHDRAW", 4, 2000L);
        provider.getBankLogDAO().insert(UUID.randomUUID(), player, "elsewhere", "DEPOSIT", 1, 3000L);
        assertEquals(2, provider.getBankLogDAO().count(faction));
        List<BankLogDAO.Entry> page = provider.getBankLogDAO().page(faction, 1, 0);
        assertEquals(1, page.size());
        assertEquals("newer", page.get(0).playerName);
        assertEquals(1, provider.getBankLogDAO().prune(1500L));
        assertEquals(1, provider.getBankLogDAO().count(faction));
    }

    @Test
    public void storedBalanceIsReadFromTheDatabaseAndDebitsAreConditional() {
        Faction loser = newFaction("loser");
        loser.setBalance(500);
        provider.getFactionDAO().insertOrUpdateFaction(loser);
        UUID id = loser.getId();
        assertEquals(500.0, provider.getFactionDAO().loadBalance(id), 1e-9);
        assertEquals(0.0, provider.getFactionDAO().loadBalance(UUID.randomUUID()), 1e-9);
        // A debit larger than the stored balance is refused and moves nothing.
        assertFalse(provider.getFactionDAO().debitIfEnough(id, 600));
        assertEquals(500.0, provider.getFactionDAO().loadBalance(id), 1e-9);
        assertTrue(provider.getFactionDAO().debitIfEnough(id, 200));
        assertEquals(300.0, provider.getFactionDAO().loadBalance(id), 1e-9);
    }

    @Test
    public void rejoinCooldownLookupReadsOneKeyAndPruneKeepsLiveRows() {
        Faction clan = newFaction("rejoin");
        provider.getFactionDAO().insertOrUpdateFaction(clan);
        UUID id = clan.getId();
        UUID expiredPlayer = UUID.randomUUID();
        UUID livePlayer = UUID.randomUUID();
        FactionDAO dao = provider.getFactionDAO();
        dao.setFeature(id, "rejoin", expiredPlayer.toString(), "100");
        dao.setFeature(id, "rejoin", livePlayer.toString(), "9999999999999");
        assertEquals("100", dao.getFeatureValue(id, "rejoin", expiredPlayer.toString()));
        assertNull(dao.getFeatureValue(id, "rejoin", UUID.randomUUID().toString()));
        assertEquals(1, RejoinCooldownFeature.pruneExpired(dao, 5_000L));
        assertNull(dao.getFeatureValue(id, "rejoin", expiredPlayer.toString()));
        assertEquals("9999999999999", dao.getFeatureValue(id, "rejoin", livePlayer.toString()));
        assertEquals(0, RejoinCooldownFeature.pruneExpired(dao, 5_000L));
    }
}
