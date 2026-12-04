package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * One row per player: the last counted login day (epoch day in the configured zone) and the streak that day ended
 * with. Created by the 2026_12_04_player_login_streak_v1 migration. The join handler reads and writes a row on the
 * database lane, so one player's read-then-write never interleaves with another login on the same lane.
 */
public class PlayerLoginStreakDAO {

    /** A stored streak. */
    public static final class Row {
        public final long lastDay;
        public final int streak;

        Row(long lastDay, int streak) {
            this.lastDay = lastDay;
            this.streak = streak;
        }
    }

    private final DatabaseProvider provider;
    private final String table;

    public PlayerLoginStreakDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getPlayerLoginStreak();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (player_uuid CHAR(36) NOT NULL PRIMARY KEY, last_day BIGINT NOT NULL, streak INT NOT NULL)");
    }

    /** The stored streak for a player, or null when the player has never logged in with streaks on. */
    public Row find(UUID playerId) {
        final Row[] found = { null };
        provider.executeSelectQuery("SELECT last_day, streak FROM " + table + " WHERE player_uuid = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            found[0] = new Row(rows.getLong(1), rows.getInt(2));
                        }
                    }
                }, playerId.toString());
        return found[0];
    }

    /** Inserts or replaces the player's row. Portable upsert: the dialect supplies the conflict clause. */
    public void save(UUID playerId, long lastDay, int streak) {
        provider.executeUpdateQuery("INSERT INTO " + table + " (player_uuid, last_day, streak) VALUES (?, ?, ?) "
                + provider.getDialect().upsertClause("player_uuid", "last_day", "streak"),
                playerId.toString(), lastDay, streak);
    }
}
