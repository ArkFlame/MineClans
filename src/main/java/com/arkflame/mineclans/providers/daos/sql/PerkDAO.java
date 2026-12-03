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
 * Persists purchased clan perks and their expiry timestamps.
 */
public class PerkDAO {
    private final DatabaseProvider provider;
    private final String table;

    public PerkDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getPerks();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, perk_key VARCHAR(32) NOT NULL,"
                + " expires_at BIGINT NOT NULL, PRIMARY KEY (faction_id, perk_key))");
    }

    public Map<String, Long> load(UUID factionId) {
        Map<String, Long> perks = new LinkedHashMap<>();
        provider.executeSelectQuery("SELECT perk_key, expires_at FROM " + table + " WHERE faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            perks.put(rows.getString(1), rows.getLong(2));
                        }
                    }
                }, factionId.toString());
        return perks;
    }

    public void save(UUID factionId, String perkKey, long expiresAt) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (faction_id, perk_key, expires_at) VALUES (?, ?, ?) "
                + provider.getDialect().upsertClause("faction_id, perk_key", "expires_at"),
                factionId.toString(), perkKey, expiresAt);
    }

    public void delete(UUID factionId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ?", factionId.toString());
    }
}
