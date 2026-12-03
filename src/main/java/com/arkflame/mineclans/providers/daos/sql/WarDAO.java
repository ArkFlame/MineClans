package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Wars that are running right now: one row per enemy declaration, keyed by the declaring clan
 * and the clan it declared on, with the time the war started. The duration timer reads from here.
 * Callers must run these methods on the database executor.
 */
public class WarDAO {
    private final DatabaseProvider provider;
    private final String table;

    /** One running war as stored: {@code attackerId} declared war on {@code defenderId}. */
    public static final class Row {
        public final UUID attackerId;
        public final UUID defenderId;
        public final long startedAt;

        public Row(UUID attackerId, UUID defenderId, long startedAt) {
            this.attackerId = attackerId;
            this.defenderId = defenderId;
            this.startedAt = startedAt;
        }
    }

    public WarDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getWars();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, enemy_id CHAR(36) NOT NULL, started_at BIGINT NOT NULL,"
                + " PRIMARY KEY (faction_id, enemy_id))");
    }

    /** Records a war start. An already running war keeps its original start time. */
    public synchronized void start(UUID attackerId, UUID defenderId, long startedAt) {
        if (find(attackerId, defenderId) != null) {
            return;
        }
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (faction_id, enemy_id, started_at) VALUES (?, ?, ?)",
                attackerId.toString(), defenderId.toString(), startedAt);
    }

    /** The running war between the two clans in either direction, or null. */
    public Row find(UUID first, UUID second) {
        final Row[] found = { null };
        provider.executeSelectQuery("SELECT faction_id, enemy_id, started_at FROM " + table
                + " WHERE (faction_id = ? AND enemy_id = ?) OR (faction_id = ? AND enemy_id = ?)",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            found[0] = toRow(rows);
                        }
                    }
                }, first.toString(), second.toString(), second.toString(), first.toString());
        return found[0];
    }

    /** Removes the war in both directions. Returns the number of rows removed. */
    public synchronized int removePair(UUID first, UUID second) {
        return provider.executeUpdateQuery("DELETE FROM " + table
                + " WHERE (faction_id = ? AND enemy_id = ?) OR (faction_id = ? AND enemy_id = ?)",
                first.toString(), second.toString(), second.toString(), first.toString());
    }

    /** Removes every running war the clan is part of, on either side. Used when the clan is disbanded. */
    public synchronized int removeFaction(UUID factionId) {
        return provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ? OR enemy_id = ?",
                factionId.toString(), factionId.toString());
    }

    /** Wars started at or before the cutoff, oldest first. */
    public List<Row> startedBefore(long cutoff) {
        final List<Row> rows = new ArrayList<>();
        provider.executeSelectQuery("SELECT faction_id, enemy_id, started_at FROM " + table
                + " WHERE started_at <= ? ORDER BY started_at ASC",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        while (resultSet.next()) {
                            rows.add(toRow(resultSet));
                        }
                    }
                }, cutoff);
        return rows;
    }

    private static Row toRow(ResultSet rows) throws SQLException {
        return new Row(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)), rows.getLong(3));
    }
}
