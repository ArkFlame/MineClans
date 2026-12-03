package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Persists clan experience, level and unspent upgrade points.
 */
public class ClanProgressDAO {
    private final DatabaseProvider provider;
    private final String table;

    public ClanProgressDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getProgress();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL PRIMARY KEY, experience BIGINT NOT NULL DEFAULT 0,"
                + " clan_level INT NOT NULL DEFAULT 0, upgrade_points INT NOT NULL DEFAULT 0)");
    }

    public static final class Progress {
        public final long experience;
        public final int level;
        public final int points;

        public Progress(long experience, int level, int points) {
            this.experience = experience;
            this.level = level;
            this.points = points;
        }
    }

    public Progress load(UUID factionId) {
        final Progress[] value = { new Progress(0L, 0, 0) };
        provider.executeSelectQuery("SELECT experience, clan_level, upgrade_points FROM " + table
                + " WHERE faction_id = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            value[0] = new Progress(rows.getLong(1), rows.getInt(2), rows.getInt(3));
                        }
                    }
                }, factionId.toString());
        return value[0];
    }

    public void save(UUID factionId, long experience, int level, int points) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (faction_id, experience, clan_level, upgrade_points) VALUES (?, ?, ?, ?) "
                + provider.getDialect().upsertClause("faction_id", "experience", "clan_level", "upgrade_points"),
                factionId.toString(), experience, level, points);
    }

    public void delete(UUID factionId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ?", factionId.toString());
    }
}
