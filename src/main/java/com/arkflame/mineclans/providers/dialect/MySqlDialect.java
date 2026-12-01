package com.arkflame.mineclans.providers.dialect;

import java.util.Collections;
import java.util.List;

import com.arkflame.mineclans.providers.DatabaseType;

public class MySqlDialect implements SqlDialect {
    @Override
    public DatabaseType getType() {
        return DatabaseType.MYSQL;
    }

    @Override
    public boolean isSqlite() {
        return false;
    }

    @Override
    public String upsertClause(String conflictColumnsCsv, String... updateColumns) {
        if (updateColumns == null || updateColumns.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder("ON DUPLICATE KEY UPDATE ");
        for (int i = 0; i < updateColumns.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(updateColumns[i]).append(" = VALUES(").append(updateColumns[i]).append(')');
        }
        return sb.toString();
    }

    @Override
    public String timestampType() {
        return "TIMESTAMP(3)";
    }

    @Override
    public String inlineIndexes(String... definitions) {
        if (definitions == null || definitions.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String definition : definitions) {
            if (definition == null || definition.trim().isEmpty()) {
                continue;
            }
            sb.append(", INDEX ").append(definition.trim());
        }
        return sb.toString();
    }

    @Override
    public List<String> createIndexStatements(String table, String... definitions) {
        return Collections.emptyList();
    }
}
