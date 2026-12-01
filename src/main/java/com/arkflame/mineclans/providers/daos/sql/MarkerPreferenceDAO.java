package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class MarkerPreferenceDAO {
    private final DatabaseProvider provider;
    private final String tableName;

    public MarkerPreferenceDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.tableName = MineClans.getSqlTableNames().getMarkerPreferences();
    }

    public void createTable() {
        String query = "CREATE TABLE IF NOT EXISTS " + tableName + " (" +
                "player_id CHAR(36) NOT NULL," +
                "marker_key VARCHAR(32) NOT NULL," +
                "enabled BOOLEAN NOT NULL," +
                "PRIMARY KEY (player_id, marker_key))";
        provider.executeUpdateQuery(query);
    }

    public void setPreference(UUID playerId, String markerKey, boolean enabled) {
        String query = "INSERT INTO " + tableName + " (player_id, marker_key, enabled) VALUES (?, ?, ?) " +
                provider.getDialect().upsertClause("player_id, marker_key", "enabled");
        provider.executeUpdateQuery(query, playerId.toString(), markerKey, enabled);
    }

    public Boolean getPreference(UUID playerId, String markerKey) {
        final boolean[] found = { false };
        final boolean[] value = { false };
        String query = "SELECT enabled FROM " + tableName + " WHERE player_id = ? AND marker_key = ?";
        provider.executeSelectQuery(query, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rs) throws SQLException {
                if (rs.next()) {
                    found[0] = true;
                    value[0] = rs.getBoolean("enabled");
                }
            }
        }, playerId.toString(), markerKey);
        return found[0] ? value[0] : null;
    }

    public void deleteByPlayer(UUID playerId) {
        String query = "DELETE FROM " + tableName + " WHERE player_id = ?";
        provider.executeUpdateQuery(query, playerId.toString());
    }
}
