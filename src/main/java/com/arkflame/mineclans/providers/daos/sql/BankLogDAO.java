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
 * Append-only history of clan bank deposits and withdrawals. Plain SQL only, so the same
 * statements run on SQLite and MySQL.
 */
public class BankLogDAO {
    private final DatabaseProvider provider;
    private final String table;

    public BankLogDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getBankLog();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, entry_id CHAR(36) NOT NULL, player_id CHAR(36) NOT NULL,"
                + " player_name VARCHAR(32) NOT NULL, action VARCHAR(16) NOT NULL, amount DOUBLE NOT NULL,"
                + " created_at BIGINT NOT NULL, PRIMARY KEY (faction_id, created_at, entry_id))");
    }

    /** One stored bank transaction. */
    public static final class Entry {
        public final String playerName;
        public final String action;
        public final double amount;
        public final long createdAt;

        public Entry(String playerName, String action, double amount, long createdAt) {
            this.playerName = playerName;
            this.action = action;
            this.amount = amount;
            this.createdAt = createdAt;
        }
    }

    public void insert(UUID factionId, UUID playerId, String playerName, String action, double amount,
            long createdAt) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (faction_id, entry_id, player_id, player_name, action, amount, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                factionId.toString(), UUID.randomUUID().toString(), playerId.toString(),
                playerName, action, amount, createdAt);
    }

    public int count(UUID factionId) {
        final int[] total = { 0 };
        provider.executeSelectQuery("SELECT COUNT(*) FROM " + table + " WHERE faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            total[0] = rows.getInt(1);
                        }
                    }
                }, factionId.toString());
        return total[0];
    }

    /** Newest first. {@code offset} is zero-based. */
    public List<Entry> page(UUID factionId, int limit, int offset) {
        final List<Entry> entries = new ArrayList<>();
        provider.executeSelectQuery("SELECT player_name, action, amount, created_at FROM " + table
                + " WHERE faction_id = ? ORDER BY created_at DESC, entry_id DESC LIMIT ? OFFSET ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            entries.add(new Entry(rows.getString(1), rows.getString(2),
                                    rows.getDouble(3), rows.getLong(4)));
                        }
                    }
                }, factionId.toString(), limit, offset);
        return entries;
    }

    /** Removes every entry of the clan. Used when the clan is disbanded. Returns the number of rows removed. */
    public int deleteByFaction(UUID factionId) {
        return provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ?", factionId.toString());
    }

    /** Deletes entries created before the cutoff. Returns the number of rows removed. */
    public int prune(long createdBefore) {
        return provider.executeUpdateQuery("DELETE FROM " + table + " WHERE created_at < ?", createdBefore);
    }
}
