package com.arkflame.mineclans.providers;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.daos.sql.SchemaMigrationDAO;

public class DatabaseMigrationRunner {
    /** Suffix of the copy a key migration builds before it is renamed into place. */
    static final String SHADOW_SUFFIX = "__mc_migrate_20260614";
    /** Suffix of the original table kept after a key migration. */
    static final String BACKUP_SUFFIX = "__mc_backup_20260614";

    private final DatabaseProvider provider;
    private final Logger logger;
    private final SchemaMigrationDAO migrationDao;

    public DatabaseMigrationRunner(DatabaseProvider provider, Logger logger) {
        this.provider = provider;
        this.logger = logger;
        this.migrationDao = new SchemaMigrationDAO(provider, MineClans.getSqlTableNames().getSchemaMigrations());
    }

    /** The body of one schema step. It may throw; the runner decides what a throw means. */
    interface Body {
        void run() throws Exception;
    }

    /** A named schema step, recorded as applied only after its body returns normally. */
    static final class Step {
        final String id;
        final Body body;

        Step(String id, Body body) {
            this.id = id;
            this.body = body;
        }
    }

    /**
     * Runs the pending steps in order. The first failure stops the run: that step is not recorded as applied, the
     * steps after it are not attempted, and a severe log names the migration. The caller still creates the DAO
     * tables, so a failed migration does not stop the plugin from starting.
     */
    public void runMigrations() {
        migrationDao.createTable();
        try {
            repairMissingKeyedTables();
        } catch (Exception e) {
            // Running the key migrations now would see the table as missing and create it empty, hiding the data.
            logger.severe("MineClans could not repair the players or invites table left missing by an earlier migration: "
                    + e.getMessage() + ". The migrations were NOT run this start. Restore the table by hand, then restart.");
            return;
        }
        for (Step step : steps()) {
            try {
                step.body.run();
            } catch (Exception e) {
                logger.severe("SCHEMA MIGRATION FAILED: " + step.id + " - " + e.getMessage()
                        + ". It is not recorded as applied, and the migrations after it were NOT run this start."
                        + " Fix the cause and restart.");
                return;
            }
        }
    }

    List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        if (!provider.isSqlite()) {
            steps.add(pending("2026_06_14_players_uuid_key_v2", "players player_id migrated to CHAR(36)",
                    this::migratePlayersUuidKeyV2));
            steps.add(pending("2026_06_14_invites_composite_key_v2", "invites migrated to composite primary key",
                    this::migrateInvitesCompositeKeyV2));
        }
        steps.add(pending("2026_06_14_factions_rally_v2", "factions rally column added", this::migrateFactionsRallyV2));
        steps.add(pending("2026_06_14_player_join_history_v1", "player_join_history table created",
                this::migratePlayerJoinHistoryV1));
        steps.add(pending("2026_06_14_marker_preferences_v1", "marker_preferences table created",
                this::migrateMarkerPreferencesV1));
        steps.add(pending("2026_12_03_faction_upgrades_v1", "faction upgrade levels table created",
                () -> provider.getUpgradeDAO().createTable()));
        steps.add(pending("2026_12_03_faction_features_v1", "faction feature settings table created",
                () -> provider.getFactionDAO().createFeatureTable()));
        steps.add(pending("2026_12_03_faction_quests_v1", "faction quest progress table created",
                () -> provider.getQuestDAO().createTable()));
        steps.add(pending("2026_12_03_faction_perks_v1", "faction perks table created",
                () -> provider.getPerkDAO().createTable()));
        steps.add(pending("2026_12_03_faction_progress_v1", "faction level progress table created",
                () -> provider.getClanProgressDAO().createTable()));
        steps.add(pending("2026_12_03_faction_upgrade_refunds_v1", "pending upgrade refunds table created",
                () -> provider.getUpgradeRefundDAO().createTable()));
        // Idempotent: CREATE TABLE IF NOT EXISTS is valid on both SQLite and MySQL, and the
        // table name comes from the configured prefix (SqlTableNames).
        steps.add(pending("2026_12_03_member_playtime_v1", "member playtime table created",
                () -> provider.getPlaytimeDAO().createTable()));
        steps.add(pending("2026_12_03_claim_trust_v1", "claim trust table created",
                () -> provider.getClaimTrustDAO().createTable()));
        steps.add(pending("2026_12_04_clan_achievements_v1", "clan achievement reward grants table created",
                () -> provider.getClanAchievementDAO().createTable()));
        steps.add(pending("2026_12_04_player_login_streak_v1", "player login streak table created",
                () -> provider.getPlayerLoginStreakDAO().createTable()));
        steps.add(pending("2026_12_04_clan_tasks_v1", "clan task counter tables created",
                () -> provider.getClanTaskDAO().createTable()));
        steps.add(pending("2026_12_03_war_results_v1", "running wars and war history tables created", () -> {
            provider.getWarDAO().createTable();
            provider.getWarHistoryDAO().createTable();
        }));
        // Chest pages whose save failed are kept here so a restart before the retry succeeds does not lose them.
        steps.add(pending("2026_12_04_chest_parked_v1", "held chest pages table created",
                () -> provider.getChestDAO().createParkedTable()));
        return steps;
    }

    private Step pending(String id, String details, Body body) {
        return new Step(id, () -> {
            if (migrationDao.isMigrationApplied(id)) {
                return;
            }
            body.run();
            migrationDao.markMigrationApplied(id, details);
        });
    }

    /**
     * Puts back a players or invites table that an earlier, non-atomic run of the MySQL key migration left missing.
     * When the table is gone and a leftover copy exists, the copy is renamed back: the original backup first (the
     * untouched old data, which the key migration then converts), otherwise the shadow (a new-key copy). Each restore is
     * logged at severe with what was renamed. Does nothing on SQLite, when the table exists, or when no copy is left.
     */
    void repairMissingKeyedTables() throws SQLException {
        if (provider.isSqlite()) {
            return;
        }
        restoreMissingTable(MineClans.getSqlTableNames().getPlayers(), "players");
        restoreMissingTable(MineClans.getSqlTableNames().getInvited(), "invites");
    }

    private void restoreMissingTable(String table, String label) throws SQLException {
        if (tableExists(table)) {
            return;
        }
        String backup = table + BACKUP_SUFFIX;
        String shadow = table + SHADOW_SUFFIX;
        String source = tableExists(backup) ? backup : tableExists(shadow) ? shadow : null;
        if (source == null) {
            return;
        }
        try (Connection conn = provider.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("RENAME TABLE " + source + " TO " + table);
        }
        logger.severe("The " + label + " table was missing after an earlier key migration. Restored it by renaming "
                + source + " back to " + table + ". Check the rows, then drop the leftover copy by hand once you are sure.");
    }

    private void migratePlayersUuidKeyV2() throws Exception {
        String playersTable = MineClans.getSqlTableNames().getPlayers();
        if (!tableExists(playersTable) || !hasTextBlobPrimaryKey(playersTable)) {
            return;
        }
        String shadowTable = playersTable + SHADOW_SUFFIX;
        String backupTable = playersTable + BACKUP_SUFFIX;
        String createShadow = "CREATE TABLE " + shadowTable + " (" +
                "player_id CHAR(36) NOT NULL PRIMARY KEY," +
                "faction_id CHAR(36) NULL," +
                "join_date TIMESTAMP(3) NULL," +
                "last_active TIMESTAMP(3) NULL," +
                "kills INT NOT NULL DEFAULT 0," +
                "deaths INT NOT NULL DEFAULT 0," +
                "power DOUBLE NOT NULL DEFAULT 1," +
                "max_power INT NOT NULL DEFAULT 10," +
                "name VARCHAR(16) NULL," +
                "INDEX idx_players_faction_id (faction_id)," +
                "INDEX idx_players_name (name))";
        String copyData = "INSERT INTO " + shadowTable + " (player_id, faction_id, join_date, last_active, kills, deaths, power, max_power, name) " +
                "SELECT " +
                "CAST(player_id AS CHAR(36)), " +
                "CAST(faction_id AS CHAR(36)), " +
                "join_date, last_active, kills, deaths, power, max_power, name " +
                "FROM " + playersTable;
        rebuildTable(playersTable, shadowTable, backupTable, createShadow, copyData);
    }

    private void migrateInvitesCompositeKeyV2() throws Exception {
        String invitedTable = MineClans.getSqlTableNames().getInvited();
        if (!tableExists(invitedTable) || !hasSingleColumnPrimaryKey(invitedTable)) {
            return;
        }
        String shadowTable = invitedTable + SHADOW_SUFFIX;
        String backupTable = invitedTable + BACKUP_SUFFIX;
        String createShadow = "CREATE TABLE " + shadowTable + " (" +
                "faction_id CHAR(36) NOT NULL," +
                "member_id CHAR(36) NOT NULL," +
                "PRIMARY KEY (faction_id, member_id)," +
                "INDEX idx_invited_member_id (member_id))";
        String copyData = "INSERT INTO " + shadowTable + " (faction_id, member_id) " +
                "SELECT CAST(faction_id AS CHAR(36)), CAST(member_id AS CHAR(36)) FROM " + invitedTable;
        rebuildTable(invitedTable, shadowTable, backupTable, createShadow, copyData);
    }

    /**
     * Rebuilds {@code table} under a new key without ever leaving it missing. The copy goes into {@code shadow}, the
     * row counts are compared, and then one multi-table RENAME (atomic in MySQL) moves the original to {@code backup}
     * and the shadow into place. If anything fails before that statement the original is untouched and the shadow is
     * dropped. A shadow left by an earlier failed start is dropped and rebuilt. A backup that exists while the table
     * still has the old key means a previous run got an unexpected state, so the step stops for a human.
     */
    void rebuildTable(String table, String shadow, String backup, String createShadow, String copyData)
            throws Exception {
        if (tableExists(backup)) {
            throw new IllegalStateException(backup + " exists while " + table
                    + " still has the old key. Manual intervention required.");
        }
        dropIfExists(shadow);
        try {
            provider.executeUpdateQuery(createShadow);
            provider.executeUpdateQuery(copyData);
            long sourceCount = countRows(table);
            long shadowCount = countRows(shadow);
            if (sourceCount != shadowCount) {
                throw new IllegalStateException("Row count mismatch in migration: source=" + sourceCount
                        + " shadow=" + shadowCount);
            }
            try (Connection conn = provider.getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("RENAME TABLE " + table + " TO " + backup + ", " + shadow + " TO " + table);
            }
        } catch (Exception e) {
            discardShadow(shadow);
            throw e;
        }
        logger.info("Migrated " + table + " to its new key. Backup: " + backup);
    }

    private void dropIfExists(String table) {
        provider.executeUpdateQuery("DROP TABLE IF EXISTS " + table);
    }

    private void discardShadow(String shadow) {
        try {
            dropIfExists(shadow);
        } catch (RuntimeException e) {
            logger.warning("Could not drop migration shadow " + shadow + ": " + e.getMessage());
        }
    }

    private void migrateFactionsRallyV2() throws SQLException {
        String factionsTable = MineClans.getSqlTableNames().getFactions();
        if (tableExists(factionsTable) && !columnExists(factionsTable, "rally")) {
            provider.executeUpdateQuery("ALTER TABLE " + factionsTable + " ADD COLUMN rally VARCHAR(255) NULL");
            logger.info("Added rally column to " + factionsTable);
        }
    }

    private void migratePlayerJoinHistoryV1() throws SQLException {
        String joinHistoryTable = MineClans.getSqlTableNames().getPlayerJoins();
        if (!tableExists(joinHistoryTable)) {
            String createTable = "CREATE TABLE " + joinHistoryTable + " (" +
                    "event_id CHAR(36) NOT NULL PRIMARY KEY," +
                    "faction_id CHAR(36) NOT NULL," +
                    "player_id CHAR(36) NOT NULL," +
                    "player_name VARCHAR(16) NOT NULL," +
                    "server_name VARCHAR(64) NOT NULL," +
                    "joined_at " + provider.getDialect().timestampType() + " NOT NULL" +
                    provider.getDialect().inlineIndexes("idx_player_joins_faction_time (faction_id, joined_at)") +
                    ")";
            provider.executeUpdateQuery(createTable);
            SqlIndexes.ensure(provider, joinHistoryTable, "idx_player_joins_faction_time", "(faction_id, joined_at)");
            logger.info("Created " + joinHistoryTable + " table");
        }
    }

    private void migrateMarkerPreferencesV1() throws SQLException {
        String markerPrefsTable = MineClans.getSqlTableNames().getMarkerPreferences();
        if (!tableExists(markerPrefsTable)) {
            String createTable = "CREATE TABLE " + markerPrefsTable + " (" +
                    "player_id CHAR(36) NOT NULL," +
                    "marker_key VARCHAR(32) NOT NULL," +
                    "enabled BOOLEAN NOT NULL," +
                    "PRIMARY KEY (player_id, marker_key))";
            provider.executeUpdateQuery(createTable);
            logger.info("Created " + markerPrefsTable + " table");
        }
    }

    private boolean tableExists(String tableName) throws SQLException {
        try (Connection conn = provider.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getTables(null, null, tableName, new String[]{"TABLE"})) {
                return rs.next();
            }
        }
    }

    void migrateInviteExpiry() throws SQLException {
        migrateInviteExpiry(MineClans.getSqlTableNames().getInvited());
    }

    void migrateInviteExpiry(String invitedTable) throws SQLException {
        String migrationId = "2026_12_03_invite_expiry_v1";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }
        if (!columnExists(invitedTable, "expires_at")) {
            provider.executeUpdateQuery("ALTER TABLE " + invitedTable + " ADD COLUMN expires_at BIGINT NOT NULL DEFAULT 0");
        }
        migrationDao.markMigrationApplied(migrationId, "invite expiry timestamps added");
    }

    /**
     * Adds the stored lowercase player name column used for case-insensitive lookups, backfills it from
     * {@code name}, and creates its index. Idempotent: the column and index are only created when missing,
     * the backfill only touches rows where {@code name_lower} is still NULL, and the marker stops later runs.
     * Runs after the players table exists, so it also covers databases created before the column existed.
     */
    void migratePlayerNameLowerV1() throws SQLException {
        String migrationId = "2026_12_03_player_name_lower_v1";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }
        String playersTable = MineClans.getSqlTableNames().getPlayers();
        if (!tableExists(playersTable)) {
            return;
        }
        if (!columnExists(playersTable, FactionPlayerDAO.NAME_LOWER_COLUMN)) {
            provider.executeUpdateQuery("ALTER TABLE " + playersTable + " ADD COLUMN "
                    + FactionPlayerDAO.NAME_LOWER_COLUMN + " VARCHAR(16) NULL");
            logger.info("Added " + FactionPlayerDAO.NAME_LOWER_COLUMN + " column to " + playersTable);
        }
        ensureIndex(playersTable, FactionPlayerDAO.NAME_LOWER_INDEX, FactionPlayerDAO.NAME_LOWER_COLUMN);
        int backfilled = provider.executeUpdateQuery("UPDATE " + playersTable + " SET "
                + FactionPlayerDAO.NAME_LOWER_COLUMN + " = LOWER(name) WHERE name IS NOT NULL AND "
                + FactionPlayerDAO.NAME_LOWER_COLUMN + " IS NULL");
        migrationDao.markMigrationApplied(migrationId, "players name_lower column backfilled: " + backfilled);
    }

    /**
     * Adds the non-key lookup indexes used by hot paths. Runs after the DAO tables exist, and is idempotent on both
     * MySQL (no CREATE INDEX IF NOT EXISTS there) and SQLite: each index is created only when it is missing.
     */
    void migrateHotPathIndexes() {
        String migrationId = "2026_12_03_hot_path_indexes_v1";
        try {
            if (migrationDao.isMigrationApplied(migrationId)) {
                return;
            }
            MineClans.SqlTableNames names = MineClans.getSqlTableNames();
            ensureIndex(names.getMembers(), "idx_members_member_id", "member_id");
            ensureIndex(names.getRelations(), "idx_relations_target_faction", "target_faction_id");
            ensureIndex(names.getRelationRequests(), "idx_relation_requests_target", "target_id");
            ensureIndex(names.getChunks(), "idx_chunks_location", "chunk_x, chunk_z, server_name, world_name");
            ensureIndex(names.getBankLog(), "idx_bank_log_created_at", "created_at");
            ensureIndex(names.getFactions() + "_features", "idx_faction_features_feature", "feature");
            migrationDao.markMigrationApplied(migrationId, "hot path lookup indexes created");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    /**
     * MySQL created {@code setting_key} as VARCHAR(24), too short for the 36-character player ids that bans,
     * mutes and rejoin cooldowns store as keys; strict mode rejects those writes. Widens the column once.
     * SQLite does not enforce VARCHAR length, so it needs nothing.
     */
    void migrateFeatureKeyWidthV1() {
        String migrationId = "2026_12_03_feature_key_width_v1";
        try {
            if (provider.isSqlite() || migrationDao.isMigrationApplied(migrationId)) {
                return;
            }
            provider.executeUpdateQuery("ALTER TABLE " + MineClans.getSqlTableNames().getFactions()
                    + "_features MODIFY setting_key VARCHAR(64) NOT NULL");
            migrationDao.markMigrationApplied(migrationId, "faction feature setting_key widened to 64 characters");
        } catch (RuntimeException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    /** Indexes the clan-side columns that war history reads filter on, so /f war history stays off full scans. */
    void migrateWarHistoryIndexesV1() {
        String migrationId = "2026_12_03_war_history_indexes_v1";
        try {
            if (migrationDao.isMigrationApplied(migrationId)) {
                return;
            }
            String table = MineClans.getSqlTableNames().getWarHistory();
            ensureIndex(table, "idx_war_history_attacker", "attacker_id");
            ensureIndex(table, "idx_war_history_defender", "defender_id");
            migrationDao.markMigrationApplied(migrationId, "war history clan indexes created");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    /** Creates the prefixed index unless the table has it under the new or the legacy (unprefixed) name. */
    private void ensureIndex(String table, String legacyName, String columns) throws SQLException {
        if (!tableExists(table)) {
            return;
        }
        try (Connection conn = provider.getConnection()) {
            String indexName = SqlIndexes.name(MineClans.getSqlTableNames(), legacyName);
            if (SqlIndexes.ensure(conn, table, indexName, legacyName, "(" + columns + ")")) {
                logger.info("Created index " + indexName + " on " + table);
            }
        }
    }

    private boolean hasTextBlobPrimaryKey(String tableName) throws SQLException {
        try (Connection conn = provider.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getPrimaryKeys(null, null, tableName)) {
                if (rs.next()) {
                    String columnName = rs.getString("COLUMN_NAME");
                    try (ResultSet colRs = meta.getColumns(null, null, tableName, columnName)) {
                        if (colRs.next()) {
                            String typeName = colRs.getString("TYPE_NAME");
                            return "TEXT".equalsIgnoreCase(typeName) || "BLOB".equalsIgnoreCase(typeName);
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean hasSingleColumnPrimaryKey(String tableName) throws SQLException {
        try (Connection conn = provider.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getPrimaryKeys(null, null, tableName)) {
                int count = 0;
                while (rs.next()) {
                    count++;
                }
                return count == 1;
            }
        }
    }

    private boolean columnExists(String tableName, String columnName) throws SQLException {
        try (Connection conn = provider.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getColumns(null, null, tableName, columnName)) {
                return rs.next();
            }
        }
    }

    private long countRows(String tableName) throws SQLException {
        try (Connection conn = provider.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            if (rs.next()) {
                return rs.getLong(1);
            }
        }
        return 0;
    }
}
