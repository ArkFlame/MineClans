package com.arkflame.mineclans.providers;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.daos.sql.SchemaMigrationDAO;

public class DatabaseMigrationRunner {
    private final DatabaseProvider provider;
    private final Logger logger;
    private final SchemaMigrationDAO migrationDao;

    public DatabaseMigrationRunner(DatabaseProvider provider, Logger logger) {
        this.provider = provider;
        this.logger = logger;
        this.migrationDao = new SchemaMigrationDAO(provider, MineClans.getSqlTableNames().getSchemaMigrations());
    }

    public void runMigrations() {
        migrationDao.createTable();
        migratePlayersUuidKeyV2();
        migrateInvitesCompositeKeyV2();
        migrateFactionsRallyV2();
        migratePlayerJoinHistoryV1();
        migrateMarkerPreferencesV1();
        String upgradeMigration = "2026_12_03_faction_upgrades_v1";
        if (!migrationDao.isMigrationApplied(upgradeMigration)) {
            provider.getUpgradeDAO().createTable();
            migrationDao.markMigrationApplied(upgradeMigration, "faction upgrade levels table created");
        }
        String featuresMigration = "2026_12_03_faction_features_v1";
        if (!migrationDao.isMigrationApplied(featuresMigration)) {
            provider.getFactionDAO().createFeatureTable();
            migrationDao.markMigrationApplied(featuresMigration, "faction feature settings table created");
        }
        String questMigration = "2026_12_03_faction_quests_v1";
        if (!migrationDao.isMigrationApplied(questMigration)) {
            provider.getQuestDAO().createTable();
            migrationDao.markMigrationApplied(questMigration, "faction quest progress table created");
        }
        String perkMigration = "2026_12_03_faction_perks_v1";
        if (!migrationDao.isMigrationApplied(perkMigration)) {
            provider.getPerkDAO().createTable();
            migrationDao.markMigrationApplied(perkMigration, "faction perks table created");
        }
        String progressMigration = "2026_12_03_faction_progress_v1";
        if (!migrationDao.isMigrationApplied(progressMigration)) {
            provider.getClanProgressDAO().createTable();
            migrationDao.markMigrationApplied(progressMigration, "faction level progress table created");
        }
        String refundMigration = "2026_12_03_faction_upgrade_refunds_v1";
        if (!migrationDao.isMigrationApplied(refundMigration)) {
            provider.getUpgradeRefundDAO().createTable();
            migrationDao.markMigrationApplied(refundMigration, "pending upgrade refunds table created");
        }
        // Idempotent: CREATE TABLE IF NOT EXISTS is valid on both SQLite and MySQL, and the
        // table name comes from the configured prefix (SqlTableNames).
        String playtimeMigration = "2026_12_03_member_playtime_v1";
        if (!migrationDao.isMigrationApplied(playtimeMigration)) {
            provider.getPlaytimeDAO().createTable();
            migrationDao.markMigrationApplied(playtimeMigration, "member playtime table created");
        }
        String claimTrustMigration = "2026_12_03_claim_trust_v1";
        if (!migrationDao.isMigrationApplied(claimTrustMigration)) {
            provider.getClaimTrustDAO().createTable();
            migrationDao.markMigrationApplied(claimTrustMigration, "claim trust table created");
        }
        String achievementsMigration = "2026_12_04_clan_achievements_v1";
        if (!migrationDao.isMigrationApplied(achievementsMigration)) {
            provider.getClanAchievementDAO().createTable();
            migrationDao.markMigrationApplied(achievementsMigration, "clan achievement reward grants table created");
        }
        String loginStreakMigration = "2026_12_04_player_login_streak_v1";
        if (!migrationDao.isMigrationApplied(loginStreakMigration)) {
            provider.getPlayerLoginStreakDAO().createTable();
            migrationDao.markMigrationApplied(loginStreakMigration, "player login streak table created");
        }
        String warsMigration = "2026_12_03_war_results_v1";
        if (!migrationDao.isMigrationApplied(warsMigration)) {
            provider.getWarDAO().createTable();
            provider.getWarHistoryDAO().createTable();
            migrationDao.markMigrationApplied(warsMigration, "running wars and war history tables created");
        }
    }

    private void migratePlayersUuidKeyV2() {
        if (provider.isSqlite()) {
            return;
        }
        String migrationId = "2026_06_14_players_uuid_key_v2";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }

        String playersTable = MineClans.getSqlTableNames().getPlayers();
        String shadowTable = playersTable + "__mc_migrate_20260614";
        String backupTable = playersTable + "__mc_backup_20260614";

        try {
            if (tableExists(playersTable) && hasTextBlobPrimaryKey(playersTable)) {
                if (tableExists(shadowTable) || tableExists(backupTable)) {
                    logger.warning("Migration tables already exist for " + playersTable + ". Manual intervention required.");
                    return;
                }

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

                provider.executeUpdateQuery(createShadow);

                String copyData = "INSERT INTO " + shadowTable + " (player_id, faction_id, join_date, last_active, kills, deaths, power, max_power, name) " +
                        "SELECT " +
                        "CAST(player_id AS CHAR(36)), " +
                        "CAST(faction_id AS CHAR(36)), " +
                        "join_date, last_active, kills, deaths, power, max_power, name " +
                        "FROM " + playersTable;

                provider.executeUpdateQuery(copyData);

                long sourceCount = countRows(playersTable);
                long shadowCount = countRows(shadowTable);

                if (sourceCount != shadowCount) {
                    logger.warning("Row count mismatch in migration: source=" + sourceCount + " shadow=" + shadowCount);
                    return;
                }

                String renameCanonical = "RENAME TABLE " + playersTable + " TO " + backupTable;
                String renameShadow = "RENAME TABLE " + shadowTable + " TO " + playersTable;

                try (Connection conn = provider.getConnection();
                     Statement stmt = conn.createStatement()) {
                    stmt.executeUpdate(renameCanonical);
                    stmt.executeUpdate(renameShadow);
                }

                logger.info("Migrated " + playersTable + " player_id from TEXT to CHAR(36). Backup: " + backupTable);
            }

            migrationDao.markMigrationApplied(migrationId, "players player_id migrated to CHAR(36)");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    private void migrateInvitesCompositeKeyV2() {
        if (provider.isSqlite()) {
            return;
        }
        String migrationId = "2026_06_14_invites_composite_key_v2";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }

        String invitedTable = MineClans.getSqlTableNames().getInvited();
        String shadowTable = invitedTable + "__mc_migrate_20260614";
        String backupTable = invitedTable + "__mc_backup_20260614";

        try {
            if (tableExists(invitedTable) && hasSingleColumnPrimaryKey(invitedTable)) {
                if (tableExists(shadowTable) || tableExists(backupTable)) {
                    logger.warning("Migration tables already exist for " + invitedTable + ". Manual intervention required.");
                    return;
                }

                String createShadow = "CREATE TABLE " + shadowTable + " (" +
                        "faction_id CHAR(36) NOT NULL," +
                        "member_id CHAR(36) NOT NULL," +
                        "PRIMARY KEY (faction_id, member_id)," +
                        "INDEX idx_invited_member_id (member_id))";

                provider.executeUpdateQuery(createShadow);

                String copyData = "INSERT INTO " + shadowTable + " (faction_id, member_id) " +
                        "SELECT CAST(faction_id AS CHAR(36)), CAST(member_id AS CHAR(36)) FROM " + invitedTable;

                provider.executeUpdateQuery(copyData);

                long sourceCount = countRows(invitedTable);
                long shadowCount = countRows(shadowTable);

                if (sourceCount != shadowCount) {
                    logger.warning("Row count mismatch in migration: source=" + sourceCount + " shadow=" + shadowCount);
                    return;
                }

                String renameCanonical = "RENAME TABLE " + invitedTable + " TO " + backupTable;
                String renameShadow = "RENAME TABLE " + shadowTable + " TO " + invitedTable;

                try (Connection conn = provider.getConnection();
                     Statement stmt = conn.createStatement()) {
                    stmt.executeUpdate(renameCanonical);
                    stmt.executeUpdate(renameShadow);
                }

                logger.info("Migrated " + invitedTable + " to composite primary key. Backup: " + backupTable);
            }

            migrationDao.markMigrationApplied(migrationId, "invites migrated to composite primary key");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    private void migrateFactionsRallyV2() {
        String migrationId = "2026_06_14_factions_rally_v2";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }

        String factionsTable = MineClans.getSqlTableNames().getFactions();

        try {
            if (tableExists(factionsTable) && !columnExists(factionsTable, "rally")) {
                String alterQuery = "ALTER TABLE " + factionsTable + " ADD COLUMN rally VARCHAR(255) NULL";
                provider.executeUpdateQuery(alterQuery);
                logger.info("Added rally column to " + factionsTable);
            }

            migrationDao.markMigrationApplied(migrationId, "factions rally column added");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    private void migratePlayerJoinHistoryV1() {
        String migrationId = "2026_06_14_player_join_history_v1";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }

        String joinHistoryTable = MineClans.getSqlTableNames().getPlayerJoins();

        try {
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

            migrationDao.markMigrationApplied(migrationId, "player_join_history table created");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
        }
    }

    private void migrateMarkerPreferencesV1() {
        String migrationId = "2026_06_14_marker_preferences_v1";
        if (migrationDao.isMigrationApplied(migrationId)) {
            return;
        }

        String markerPrefsTable = MineClans.getSqlTableNames().getMarkerPreferences();

        try {
            if (!tableExists(markerPrefsTable)) {
                String createTable = "CREATE TABLE " + markerPrefsTable + " (" +
                        "player_id CHAR(36) NOT NULL," +
                        "marker_key VARCHAR(32) NOT NULL," +
                        "enabled BOOLEAN NOT NULL," +
                        "PRIMARY KEY (player_id, marker_key))";
                provider.executeUpdateQuery(createTable);
                logger.info("Created " + markerPrefsTable + " table");
            }

            migrationDao.markMigrationApplied(migrationId, "marker_preferences table created");
        } catch (SQLException e) {
            logger.severe("Migration failed: " + migrationId + " - " + e.getMessage());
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
