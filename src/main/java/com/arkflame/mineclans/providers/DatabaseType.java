package com.arkflame.mineclans.providers;

public enum DatabaseType {
    SQLITE,
    MYSQL;

    public static DatabaseType parse(String raw) {
        if (raw == null) {
            throw new DatabaseException("DatabaseType", "Database type is not set. Valid values: SQLITE, MYSQL");
        }
        String value = raw.trim();
        if (value.equalsIgnoreCase("SQLITE")) {
            return SQLITE;
        }
        if (value.equalsIgnoreCase("MYSQL")) {
            return MYSQL;
        }
        throw new DatabaseException("DatabaseType",
                "Invalid database type '" + raw + "'. Valid values: SQLITE, MYSQL");
    }

    public boolean isSqlite() {
        return this == SQLITE;
    }

    public boolean isMySql() {
        return this == MYSQL;
    }
}
