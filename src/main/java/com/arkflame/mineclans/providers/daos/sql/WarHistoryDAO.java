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
 * Append-only record of finished wars. Clan names are stored with each row so the history still
 * reads correctly after a clan is renamed or disbanded. A draw has an empty winner id.
 * Plain SQL only, so the same statements run on SQLite and MySQL.
 */
public class WarHistoryDAO {
    private final DatabaseProvider provider;
    private final String table;

    /** One finished war, newest first in {@link #page}. */
    public static final class Entry {
        public final String attackerName;
        public final String defenderName;
        public final String winnerName;
        public final String reason;
        public final long attackerKills;
        public final long defenderKills;
        public final double reward;
        public final long endedAt;

        public Entry(String attackerName, String defenderName, String winnerName, String reason,
                long attackerKills, long defenderKills, double reward, long endedAt) {
            this.attackerName = attackerName;
            this.defenderName = defenderName;
            this.winnerName = winnerName;
            this.reason = reason;
            this.attackerKills = attackerKills;
            this.defenderKills = defenderKills;
            this.reward = reward;
            this.endedAt = endedAt;
        }
    }

    public WarHistoryDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getWarHistory();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (war_id CHAR(36) NOT NULL PRIMARY KEY, attacker_id CHAR(36) NOT NULL,"
                + " attacker_name VARCHAR(128) NOT NULL, defender_id CHAR(36) NOT NULL,"
                + " defender_name VARCHAR(128) NOT NULL, winner_id CHAR(36) NOT NULL,"
                + " winner_name VARCHAR(128) NOT NULL, reason VARCHAR(16) NOT NULL,"
                + " attacker_kills BIGINT NOT NULL, defender_kills BIGINT NOT NULL,"
                + " reward DOUBLE NOT NULL, started_at BIGINT NOT NULL, ended_at BIGINT NOT NULL)");
    }

    public void insert(String warId, String attackerId, String attackerName, String defenderId,
            String defenderName, String winnerId, String winnerName, String reason, long attackerKills,
            long defenderKills, double reward, long startedAt, long endedAt) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (war_id, attacker_id, attacker_name, defender_id, defender_name, winner_id, winner_name,"
                + " reason, attacker_kills, defender_kills, reward, started_at, ended_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                warId, attackerId, attackerName, defenderId, defenderName, winnerId, winnerName, reason,
                attackerKills, defenderKills, reward, startedAt, endedAt);
    }

    /** True when a finished-war row with this id is already stored (the settlement was paid). */
    public boolean exists(String warId) {
        final boolean[] found = { false };
        provider.executeSelectQuery("SELECT 1 FROM " + table + " WHERE war_id = ?", new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                found[0] = rows.next();
            }
        }, warId);
        return found[0];
    }

    /** Wars the clan took part in, on either side. */
    public int count(UUID factionId) {
        final int[] total = { 0 };
        provider.executeSelectQuery("SELECT COUNT(*) FROM " + table + " WHERE attacker_id = ? OR defender_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            total[0] = rows.getInt(1);
                        }
                    }
                }, factionId.toString(), factionId.toString());
        return total[0];
    }

    /** The clan's wars, newest first. {@code offset} is zero-based. */
    public List<Entry> page(UUID factionId, int limit, int offset) {
        final List<Entry> entries = new ArrayList<>();
        provider.executeSelectQuery("SELECT attacker_name, defender_name, winner_name, reason, attacker_kills,"
                + " defender_kills, reward, ended_at FROM " + table
                + " WHERE attacker_id = ? OR defender_id = ?"
                + " ORDER BY ended_at DESC, war_id DESC LIMIT ? OFFSET ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            entries.add(new Entry(rows.getString(1), rows.getString(2), rows.getString(3),
                                    rows.getString(4), rows.getLong(5), rows.getLong(6), rows.getDouble(7),
                                    rows.getLong(8)));
                        }
                    }
                }, factionId.toString(), factionId.toString(), limit, offset);
        return entries;
    }
}
