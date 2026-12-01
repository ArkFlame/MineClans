package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class SchemaMigrationDAO {
    private final DatabaseProvider provider;
    private final String tableName;

    public SchemaMigrationDAO(DatabaseProvider provider, String tableName) {
        this.provider = provider;
        this.tableName = tableName;
    }

    public void createTable() {
        String query = "CREATE TABLE IF NOT EXISTS " + tableName + " (" +
                "migration_id VARCHAR(64) NOT NULL PRIMARY KEY," +
                "applied_at " + provider.getDialect().timestampType() + " NOT NULL," +
                "details VARCHAR(255) NULL)";
        provider.executeUpdateQuery(query);
    }

    public boolean isMigrationApplied(String migrationId) {
        final AtomicBoolean applied = new AtomicBoolean(false);
        String query = "SELECT 1 FROM " + tableName + " WHERE migration_id = ?";
        provider.executeSelectQuery(query, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rs) throws SQLException {
                applied.set(rs.next());
            }
        }, migrationId);
        return applied.get();
    }

    public void markMigrationApplied(String migrationId, String details) {
        String query = "INSERT INTO " + tableName + " (migration_id, applied_at, details) VALUES (?, CURRENT_TIMESTAMP, ?)";
        provider.executeUpdateQuery(query, migrationId, details);
    }

    public String getMigrationDetails(String migrationId) {
        final AtomicReference<String> details = new AtomicReference<>(null);
        String query = "SELECT details FROM " + tableName + " WHERE migration_id = ?";
        provider.executeSelectQuery(query, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rs) throws SQLException {
                if (rs.next()) {
                    details.set(rs.getString("details"));
                }
            }
        }, migrationId);
        return details.get();
    }
}
