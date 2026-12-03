package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Persists kills that a clan scored against a clan it is at war with (enemy relation).
 * One row per ordered pair: {@code faction_id} killed {@code enemy_id} members that many times.
 * Callers must run these methods on the database executor.
 */
public class WarKillDAO {
    private final DatabaseProvider provider;
    private final String table;

    public WarKillDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getWarKills();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, enemy_id CHAR(36) NOT NULL, kills BIGINT NOT NULL DEFAULT 0,"
                + " PRIMARY KEY (faction_id, enemy_id))");
    }

    /**
     * Adds one kill. Update-then-insert keeps the statement portable across SQL dialects;
     * the monitor serializes the two steps for the two database executor threads.
     */
    public synchronized void addKill(UUID factionId, UUID enemyId) {
        int updated = provider.executeUpdateQuery("UPDATE " + table
                + " SET kills = kills + 1 WHERE faction_id = ? AND enemy_id = ?", factionId.toString(),
                enemyId.toString());
        if (updated == 0) {
            provider.executeUpdateQuery("INSERT INTO " + table
                    + " (faction_id, enemy_id, kills) VALUES (?, ?, 1)", factionId.toString(), enemyId.toString());
        }
    }

    public long kills(UUID factionId, UUID enemyId) {
        final long[] value = { 0L };
        provider.executeSelectQuery("SELECT kills FROM " + table + " WHERE faction_id = ? AND enemy_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            value[0] = rows.getLong(1);
                        }
                    }
                }, factionId.toString(), enemyId.toString());
        return value[0];
    }

    /** Forgets every tally the clan is part of, on either side. Used when the clan is disbanded. */
    public synchronized void removeFaction(UUID factionId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ? OR enemy_id = ?",
                factionId.toString(), factionId.toString());
    }

    /** Ends a war: forgets the kills scored in both directions between the two clans. */
    public synchronized void clearPair(UUID first, UUID second) {
        provider.executeUpdateQuery("DELETE FROM " + table
                + " WHERE (faction_id = ? AND enemy_id = ?) OR (faction_id = ? AND enemy_id = ?)",
                first.toString(), second.toString(), second.toString(), first.toString());
    }
}
