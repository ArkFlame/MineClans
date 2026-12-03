package com.arkflame.mineclans.providers.daos.sql;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.services.UpgradeType;

public class UpgradeDAO {
    private final DatabaseProvider provider;
    private final String table = MineClans.getSqlTableNames().getFactions() + "_upgrades";

    public UpgradeDAO(DatabaseProvider provider) {
        this.provider = provider;
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (faction_id CHAR(36) NOT NULL, upgrade_key VARCHAR(32) NOT NULL, upgrade_level INT NOT NULL,"
                + " PRIMARY KEY (faction_id, upgrade_key))");
    }

    public Map<UpgradeType, Integer> load(UUID factionId) {
        Map<UpgradeType, Integer> levels = new EnumMap<>(UpgradeType.class);
        provider.executeSelectQuery("SELECT upgrade_key, upgrade_level FROM " + table + " WHERE faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            String key = rows.getString(1);
                            for (UpgradeType type : UpgradeType.values()) {
                                if (type.key().equals(key)) levels.put(type, rows.getInt(2));
                            }
                        }
                    }
                }, factionId);
        return levels;
    }

    public boolean advance(UUID factionId, UUID owner, UpgradeType type, int expected) {
        return provider.withTransaction(connection -> {
            if (!owner.toString().equalsIgnoreCase(provider.getFactionDAO().lockOwner(connection, factionId))) {
                return false;
            }
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT upgrade_level FROM " + table + " WHERE faction_id = ? AND upgrade_key = ?")) {
                query.setString(1, factionId.toString());
                query.setString(2, type.key());
                try (ResultSet rows = query.executeQuery()) {
                    if ((rows.next() ? rows.getInt(1) : 0) != expected) return false;
                }
            }
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + table
                    + " (faction_id, upgrade_key, upgrade_level) VALUES (?, ?, ?) "
                    + provider.getDialect().upsertClause("faction_id, upgrade_key", "upgrade_level"))) {
                insert.setString(1, factionId.toString());
                insert.setString(2, type.key());
                insert.setInt(3, expected + 1);
                insert.executeUpdate();
            }
            return true;
        });
    }

    public void delete(UUID factionId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ?", factionId);
    }
}
