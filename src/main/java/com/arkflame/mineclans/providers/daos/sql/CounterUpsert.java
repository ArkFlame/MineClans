package com.arkflame.mineclans.providers.daos.sql;

/**
 * Update-then-insert for a counter row. The update is atomic on its own, but when it changes no row the insert races
 * with any other thread doing the same key: the second insert fails on the primary key and its increment is lost.
 * The two statements therefore run under one lock. Callers are database-executor threads only.
 */
final class CounterUpsert {

    /** The one statement call the upsert needs; the DAOs pass {@code provider::executeUpdateQuery}. */
    interface Sql {
        int update(String query, Object... params);
    }

    private CounterUpsert() {
    }

    static void upsert(Object lock, Sql sql, String updateQuery, Object[] updateParams, String insertQuery,
            Object[] insertParams) {
        synchronized (lock) {
            if (sql.update(updateQuery, updateParams) == 0) {
                sql.update(insertQuery, insertParams);
            }
        }
    }
}
