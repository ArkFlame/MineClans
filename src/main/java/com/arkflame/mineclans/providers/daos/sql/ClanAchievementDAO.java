package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseException;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * One row per (clan, tier) reward that was granted. Created by the 2026_12_04_clan_achievements_v1 migration. The
 * primary key makes a grant happen once: {@link #grantIfAbsent} is a single INSERT that the database resolves
 * atomically, so two racing callers cannot both see "granted". Callers run these methods on the database executor.
 */
public class ClanAchievementDAO {
    private static final int MYSQL_DUPLICATE_KEY = 1062;
    private final DatabaseProvider provider;
    private final String table;

    public ClanAchievementDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getClanAchievements();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (clan_id CHAR(36) NOT NULL, tier_key VARCHAR(64) NOT NULL, granted_at BIGINT NOT NULL,"
                + " PRIMARY KEY (clan_id, tier_key))");
    }

    /**
     * Records a grant unless the clan already has this tier. Returns true only for the call that inserted the row.
     * SQLite and MySQL spell the ignore-duplicate insert differently; both resolve the race in the database.
     */
    public boolean grantIfAbsent(UUID clanId, String tierKey, long grantedAt) {
        boolean sqlite = provider.isSqlite();
        try {
            int inserted = provider.executeUpdateQuery(insertVerb(sqlite) + table
                    + " (clan_id, tier_key, granted_at) VALUES (?, ?, ?)",
                    clanId.toString(), tierKey, grantedAt);
            return inserted == 1;
        } catch (DatabaseException e) {
            if (isDuplicateKey(sqlite, e.getVendorCode())) {
                return false;
            }
            throw e;
        }
    }

    /**
     * The insert prefix. SQLite ignores duplicates in the statement itself. MySQL uses a plain INSERT: INSERT IGNORE
     * would also hide truncation, foreign-key and other errors as "already granted", so the duplicate is caught below.
     */
    public static String insertVerb(boolean sqlite) {
        return sqlite ? "INSERT OR IGNORE INTO " : "INSERT INTO ";
    }

    /** True only for the MySQL duplicate-key error (1062), the one failure that means "already granted". */
    public static boolean isDuplicateKey(boolean sqlite, int vendorCode) {
        return !sqlite && vendorCode == MYSQL_DUPLICATE_KEY;
    }

    /** Every tier key the clan has been granted. */
    public Set<String> granted(UUID clanId) {
        final Set<String> keys = new HashSet<>();
        provider.executeSelectQuery("SELECT tier_key FROM " + table + " WHERE clan_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            keys.add(rows.getString(1));
                        }
                    }
                }, clanId.toString());
        return keys;
    }

    /** When the grant was recorded, or null when the clan does not have it. */
    public Long grantedAt(UUID clanId, String tierKey) {
        final Long[] value = { null };
        provider.executeSelectQuery("SELECT granted_at FROM " + table + " WHERE clan_id = ? AND tier_key = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            value[0] = rows.getLong(1);
                        }
                    }
                }, clanId.toString(), tierKey);
        return value[0];
    }

    /** Clears a disbanded clan's grants. Part of the disband purge. */
    public void deleteByClan(UUID clanId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE clan_id = ?", clanId.toString());
    }
}
