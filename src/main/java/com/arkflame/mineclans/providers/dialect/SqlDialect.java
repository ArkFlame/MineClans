package com.arkflame.mineclans.providers.dialect;

import java.util.List;

import com.arkflame.mineclans.providers.DatabaseType;

public interface SqlDialect {
    DatabaseType getType();

    boolean isSqlite();

    String upsertClause(String conflictColumnsCsv, String... updateColumns);

    String timestampType();

    String inlineIndexes(String... definitions);

    List<String> createIndexStatements(String table, String... definitions);
}
