package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Persists per-clan quest progress. Each quest row is scoped to the period it
 * belongs to (for example {@code 2026-12-03} for daily quests), so a new period
 * starts from zero without deleting the previous one.
 */
public class QuestDAO {
    private final DatabaseProvider provider;
    private final String table;

    public QuestDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getQuestProgress();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, quest_id VARCHAR(32) NOT NULL,"
                + " period_key VARCHAR(16) NOT NULL, progress INT NOT NULL DEFAULT 0,"
                + " completed BOOLEAN NOT NULL DEFAULT FALSE, claimed BOOLEAN NOT NULL DEFAULT FALSE,"
                + " PRIMARY KEY (faction_id, quest_id, period_key))");
    }

    public Map<String, Integer> loadProgress(UUID factionId, String periodKey) {
        Map<String, Integer> progress = new LinkedHashMap<>();
        provider.executeSelectQuery("SELECT quest_id, progress FROM " + table
                + " WHERE faction_id = ? AND period_key = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            progress.put(rows.getString(1), rows.getInt(2));
                        }
                    }
                }, factionId.toString(), periodKey);
        return progress;
    }

    public Map<String, Boolean> loadClaimed(UUID factionId, String periodKey) {
        Map<String, Boolean> claimed = new LinkedHashMap<>();
        provider.executeSelectQuery("SELECT quest_id, claimed FROM " + table
                + " WHERE faction_id = ? AND period_key = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            claimed.put(rows.getString(1), rows.getBoolean(2));
                        }
                    }
                }, factionId.toString(), periodKey);
        return claimed;
    }

    public void save(UUID factionId, String questId, String periodKey, int progress, boolean completed,
            boolean claimed) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (faction_id, quest_id, period_key, progress, completed, claimed) VALUES (?, ?, ?, ?, ?, ?) "
                + provider.getDialect().upsertClause("faction_id, quest_id, period_key",
                        "progress", "completed", "claimed"),
                factionId.toString(), questId, periodKey, progress, completed, claimed);
    }

    public void delete(UUID factionId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ?", factionId.toString());
    }
}
