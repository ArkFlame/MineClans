package com.arkflame.mineclans.providers.dialect;

import java.util.ArrayList;
import java.util.List;

import com.arkflame.mineclans.providers.DatabaseType;

public class SqliteDialect implements SqlDialect {
    @Override
    public DatabaseType getType() {
        return DatabaseType.SQLITE;
    }

    @Override
    public boolean isSqlite() {
        return true;
    }

    @Override
    public String upsertClause(String conflictColumnsCsv, String... updateColumns) {
        StringBuilder sb = new StringBuilder("ON CONFLICT(").append(conflictColumnsCsv).append(')');
        if (updateColumns == null || updateColumns.length == 0) {
            sb.append(" DO NOTHING");
            return sb.toString();
        }
        sb.append(" DO UPDATE SET ");
        for (int i = 0; i < updateColumns.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(updateColumns[i]).append(" = excluded.").append(updateColumns[i]);
        }
        return sb.toString();
    }

    @Override
    public String timestampType() {
        return "TIMESTAMP";
    }

    @Override
    public String inlineIndexes(String... definitions) {
        return "";
    }

    @Override
    public List<String> createIndexStatements(String table, String... definitions) {
        List<String> statements = new ArrayList<>();
        if (definitions == null) {
            return statements;
        }
        for (String definition : definitions) {
            if (definition == null || definition.trim().isEmpty()) {
                continue;
            }
            String trimmed = definition.trim();
            int space = trimmed.indexOf(' ');
            if (space <= 0) {
                continue;
            }
            String name = trimmed.substring(0, space);
            String columns = trimmed.substring(space + 1).trim();
            statements.add("CREATE INDEX IF NOT EXISTS " + name + " ON " + table + " " + columns);
        }
        return statements;
    }
}
