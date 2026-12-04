package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Accumulated online seconds per player (member playtime). One row per player. Created by the
 * 2026_12_03_member_playtime_v1 migration. Callers run these methods on the database executor.
 */
public class PlaytimeDAO {
    private final DatabaseProvider provider;
    private final String table;
    /** Serializes the update-then-insert across the database executor threads. */
    private final Object writeLock = new Object();

    public PlaytimeDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getPlaytime();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (player_id CHAR(36) NOT NULL PRIMARY KEY, seconds BIGINT NOT NULL DEFAULT 0)");
    }

    /**
     * Adds seconds to a player's total. Update-then-insert keeps the statement portable across
     * SQLite and MySQL; the monitor serializes the two steps for the database executor threads.
     */
    public void add(UUID playerId, long seconds) {
        if (seconds <= 0L) {
            return;
        }
        CounterUpsert.upsert(writeLock, provider::executeUpdateQuery,
                "UPDATE " + table + " SET seconds = seconds + ? WHERE player_id = ?",
                new Object[] { seconds, playerId.toString() },
                "INSERT INTO " + table + " (player_id, seconds) VALUES (?, ?)",
                new Object[] { playerId.toString(), seconds });
    }

    public long seconds(UUID playerId) {
        final long[] value = { 0L };
        provider.executeSelectQuery("SELECT seconds FROM " + table + " WHERE player_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            value[0] = rows.getLong(1);
                        }
                    }
                }, playerId.toString());
        return value[0];
    }
}
