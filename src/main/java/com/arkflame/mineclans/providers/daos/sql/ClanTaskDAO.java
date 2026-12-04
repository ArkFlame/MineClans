package com.arkflame.mineclans.providers.daos.sql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.services.TaskRules;

/**
 * The clan task counter. {@code clan_task_log} holds one row per counted completion, keyed by (clan, task type, task
 * key, period), so a retried write is a no-op. {@code clan_task_stats} holds the running totals. A record writes the
 * log row and the totals in one JDBC transaction: either both happen or neither does, so a failed attempt can be
 * retried without double counting.
 *
 * <p>Callers are database-executor threads only. The lock serialises the update-then-insert of the totals row: two
 * first completions of the same clan that land together would otherwise both insert and one would fail on the key.
 */
public class ClanTaskDAO {
    private final DatabaseProvider provider;
    private final String statsTable;
    private final String logTable;
    private final String factionsTable;
    private final Object lock = new Object();

    /** Running totals for one clan. */
    public static final class Totals {
        public static final Totals ZERO = new Totals(0, 0, 0, 0);

        public final int tasks;
        public final int quests;
        public final int events;
        public final int wins;

        public Totals(int tasks, int quests, int events, int wins) {
            this.tasks = tasks;
            this.quests = quests;
            this.events = events;
            this.wins = wins;
        }
    }

    /** Outcome of a record: whether this call counted the completion, and the totals afterwards. */
    public static final class Result {
        public final boolean added;
        public final Totals totals;

        Result(boolean added, Totals totals) {
            this.added = added;
            this.totals = totals;
        }
    }

    public ClanTaskDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.statsTable = MineClans.getSqlTableNames().getClanTaskStats();
        this.logTable = MineClans.getSqlTableNames().getClanTaskLog();
        this.factionsTable = MineClans.getSqlTableNames().getFactions();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + statsTable
                + " (clan_id CHAR(36) NOT NULL PRIMARY KEY, tasks_completed INT NOT NULL DEFAULT 0,"
                + " quests_completed INT NOT NULL DEFAULT 0, events_completed INT NOT NULL DEFAULT 0,"
                + " events_won INT NOT NULL DEFAULT 0, updated_at BIGINT NOT NULL DEFAULT 0)");
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + logTable
                + " (clan_id CHAR(36) NOT NULL, task_type VARCHAR(16) NOT NULL, task_key VARCHAR(96) NOT NULL,"
                + " period_key VARCHAR(32) NOT NULL, at BIGINT NOT NULL,"
                + " PRIMARY KEY (clan_id, task_type, task_key, period_key))");
    }

    /**
     * Counts one completion once. The first call for a (clan, type, key, period) adds {@code credit} to the totals;
     * any later call with the same key returns {@code added=false} and leaves the totals alone.
     */
    public Result record(UUID clanId, String taskType, String taskKey, String periodKey, TaskRules.Credit credit,
            long now) {
        return record(clanId, taskType, taskKey, periodKey, credit, now, 0, 0);
    }

    /**
     * As {@link #record(UUID, String, String, String, TaskRules.Credit, long)}, with per-period caps: at most
     * {@code dailyCap} counted completions in the UTC day and {@code weeklyCap} in the ISO week that contain
     * {@code now}, both counted from the log rows. Zero means unlimited. A completion over a cap is refused: nothing
     * is logged and the totals stay as they were, so it can count again in a later window.
     */
    public Result record(UUID clanId, String taskType, String taskKey, String periodKey, TaskRules.Credit credit,
            long now, int dailyCap, int weeklyCap) {
        String clan = clanId.toString();
        String insertLog = (provider.isSqlite() ? "INSERT OR IGNORE INTO " : "INSERT IGNORE INTO ") + logTable
                + " (clan_id, task_type, task_key, period_key, at) VALUES (?, ?, ?, ?, ?)";
        String updateStats = "UPDATE " + statsTable + " SET tasks_completed = tasks_completed + ?,"
                + " quests_completed = quests_completed + ?, events_completed = events_completed + ?,"
                + " events_won = events_won + ?, updated_at = ? WHERE clan_id = ?";
        String insertStats = "INSERT INTO " + statsTable
                + " (clan_id, tasks_completed, quests_completed, events_completed, events_won, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?)";
        synchronized (lock) {
            return provider.withTransaction(connection -> {
                if (!underCaps(connection, clan, now, dailyCap, weeklyCap)) {
                    return new Result(false, read(connection, clan));
                }
                boolean added;
                try (PreparedStatement statement = connection.prepareStatement(insertLog)) {
                    statement.setString(1, clan);
                    statement.setString(2, taskType);
                    statement.setString(3, taskKey);
                    statement.setString(4, periodKey);
                    statement.setLong(5, now);
                    added = statement.executeUpdate() == 1;
                }
                if (added) {
                    applyCredit(connection, updateStats, insertStats, clan, credit, now);
                }
                return new Result(added, read(connection, clan));
            });
        }
    }

    /** True when the clan may count one more completion at {@code now} under both caps (zero means no cap). */
    private boolean underCaps(Connection connection, String clan, long now, int dailyCap, int weeklyCap)
            throws SQLException {
        if (dailyCap > 0 && !TaskRules.underCap(countLogSince(connection, clan,
                TaskRules.windowStart(TaskRules.Window.DAY, now)), dailyCap)) {
            return false;
        }
        return weeklyCap <= 0 || TaskRules.underCap(countLogSince(connection, clan,
                TaskRules.windowStart(TaskRules.Window.WEEK, now)), weeklyCap);
    }

    /** Completions logged for a clan at or after {@code since}, from clan_task_log. */
    private long countLogSince(Connection connection, String clan, long since) throws SQLException {
        try (PreparedStatement count = connection.prepareStatement("SELECT COUNT(*) FROM " + logTable
                + " WHERE clan_id = ? AND at >= ?")) {
            count.setString(1, clan);
            count.setLong(2, since);
            try (ResultSet rows = count.executeQuery()) {
                return rows.next() ? rows.getLong(1) : 0L;
            }
        }
    }

    private static void applyCredit(Connection connection, String updateStats, String insertStats, String clan,
            TaskRules.Credit credit, long now) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(updateStats)) {
            update.setInt(1, credit.tasks);
            update.setInt(2, credit.quests);
            update.setInt(3, credit.events);
            update.setInt(4, credit.wins);
            update.setLong(5, now);
            update.setString(6, clan);
            if (update.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(insertStats)) {
            insert.setString(1, clan);
            insert.setInt(2, credit.tasks);
            insert.setInt(3, credit.quests);
            insert.setInt(4, credit.events);
            insert.setInt(5, credit.wins);
            insert.setLong(6, now);
            insert.executeUpdate();
        }
    }

    private Totals read(Connection connection, String clan) throws SQLException {
        try (PreparedStatement select = connection.prepareStatement("SELECT tasks_completed, quests_completed,"
                + " events_completed, events_won FROM " + statsTable + " WHERE clan_id = ?")) {
            select.setString(1, clan);
            try (ResultSet rows = select.executeQuery()) {
                if (!rows.next()) {
                    return Totals.ZERO;
                }
                return new Totals(rows.getInt(1), rows.getInt(2), rows.getInt(3), rows.getInt(4));
            }
        }
    }

    /**
     * One page of clans ranked by tasks completed, highest first, ties by clan id. Each entry is {name, tasks, events
     * won}. A clan without a faction row (disbanded) is left out. Runs on the database lane.
     */
    public List<String[]> top(int limit, int offset) {
        List<String[]> entries = new ArrayList<>();
        provider.executeSelectQuery("SELECT f.name, t.tasks_completed, t.events_won FROM " + statsTable
                + " t JOIN " + factionsTable + " f ON t.clan_id = f.faction_id"
                + " ORDER BY t.tasks_completed DESC, t.clan_id ASC LIMIT ? OFFSET ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            entries.add(new String[] {rows.getString(1), Integer.toString(rows.getInt(2)),
                                    Integer.toString(rows.getInt(3))});
                        }
                    }
                }, limit, offset);
        return entries;
    }

    /**
     * A clan's 1-based rank by tasks completed among every clan with a totals row (ties share a rank). Zero when the
     * clan has no row. Disbanded clans lose their rows in ClanDataPurge, so they do not take ranks here.
     */
    public int rankOf(UUID clanId) {
        String clan = clanId.toString();
        return provider.withTransaction(connection -> {
            Integer own = null;
            try (PreparedStatement select = connection.prepareStatement("SELECT tasks_completed FROM " + statsTable
                    + " WHERE clan_id = ?")) {
                select.setString(1, clan);
                try (ResultSet rows = select.executeQuery()) {
                    if (rows.next()) {
                        own = rows.getInt(1);
                    }
                }
            }
            if (own == null) {
                return 0;
            }
            try (PreparedStatement count = connection.prepareStatement("SELECT COUNT(*) FROM " + statsTable
                    + " WHERE tasks_completed > ?")) {
                count.setInt(1, own);
                try (ResultSet rows = count.executeQuery()) {
                    return rows.next() ? rows.getInt(1) + 1 : 1;
                }
            }
        });
    }

    /** Current totals for a clan; zeros when it has none. */
    public Totals load(UUID clanId) {
        String clan = clanId.toString();
        return provider.withTransaction(connection -> read(connection, clan));
    }

    /** Removes a clan's totals and its log, so a later clan with the same id starts from zero. */
    public void delete(UUID clanId) {
        String clan = clanId.toString();
        synchronized (lock) {
            provider.withTransaction(connection -> {
                try (PreparedStatement log = connection.prepareStatement(
                        "DELETE FROM " + logTable + " WHERE clan_id = ?")) {
                    log.setString(1, clan);
                    log.executeUpdate();
                }
                try (PreparedStatement stats = connection.prepareStatement(
                        "DELETE FROM " + statsTable + " WHERE clan_id = ?")) {
                    stats.setString(1, clan);
                    stats.executeUpdate();
                }
                return null;
            });
        }
    }
}
