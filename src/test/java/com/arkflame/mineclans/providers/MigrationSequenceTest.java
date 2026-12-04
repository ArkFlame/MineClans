package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Sequencing of the MySQL players key migration against a recording JDBC fake (java.lang.reflect.Proxy for
 * Connection, DatabaseMetaData, Statement and ResultSet). The fake keeps table state, so each test can check the
 * end state as well as the order of statements.
 */
public class MigrationSequenceTest {
    private static final Logger LOGGER = Logger.getLogger("MigrationSequenceTest");
    private static final String STEP_ID = "2026_06_14_players_uuid_key_v2";
    private static String backup() {
        return MineClans.getSqlTableNames().getPlayers() + "__mc_backup_20260614";
    }

    private static String shadow() {
        return MineClans.getSqlTableNames().getPlayers() + "__mc_migrate_20260614";
    }

    /** A fake MySQL: table name to player_id type and row count, plus the applied migration ids. */
    static final class FakeDb {
        static final class Table {
            final String playerIdType;
            final int rows;

            Table(String playerIdType, int rows) {
                this.playerIdType = playerIdType;
                this.rows = rows;
            }
        }

        final Map<String, Table> tables = new LinkedHashMap<>();
        final Set<String> applied = new HashSet<>();
        final List<String> log = new ArrayList<>();
        /** Statements containing this text fail before they take effect. Null means no failure. */
        String failOn;

        Statement statement() {
            return proxy(Statement.class, (p, m, a) -> {
                switch (m.getName()) {
                    case "executeUpdate": return execute((String) a[0], new Object[0]);
                    case "executeQuery": return countRows((String) a[0]);
                    default: return housekeeping(p, m, a);
                }
            });
        }

        private DatabaseMetaData metaData() {
            return proxy(DatabaseMetaData.class, (p, m, a) -> {
                switch (m.getName()) {
                    case "getTables": {
                        String name = (String) a[2];
                        return rows(tables.containsKey(name) ? one(new LinkedHashMap<String, Object>()) : none());
                    }
                    case "getPrimaryKeys": {
                        String name = (String) a[2];
                        if (!tables.containsKey(name)) {
                            return rows(none());
                        }
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("COLUMN_NAME", "player_id");
                        return rows(one(row));
                    }
                    case "getColumns": {
                        String name = (String) a[2];
                        String column = (String) a[3];
                        Table table = tables.get(name);
                        if (table == null || !"player_id".equals(column)) {
                            return rows(none());
                        }
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("TYPE_NAME", table.playerIdType);
                        return rows(one(row));
                    }
                    default: return housekeeping(p, m, a);
                }
            });
        }

        /** Runs one statement. Returns the update count. */
        int execute(String sql, Object[] params) throws SQLException {
            log.add(sql);
            if (failOn != null && sql.contains(failOn)) {
                throw new SQLException("injected failure on: " + failOn);
            }
            if (sql.startsWith("CREATE TABLE ")) {
                String name = nameAfter(sql, "CREATE TABLE ");
                if (!tables.containsKey(name)) {
                    tables.put(name, new Table("CHAR", 0));
                }
            } else if (sql.startsWith("CREATE TABLE IF NOT EXISTS ")) {
                String name = nameAfter(sql, "CREATE TABLE IF NOT EXISTS ");
                if (!tables.containsKey(name)) {
                    tables.put(name, new Table("CHAR", 0));
                }
            } else if (sql.startsWith("DROP TABLE IF EXISTS ")) {
                tables.remove(nameAfter(sql, "DROP TABLE IF EXISTS "));
            } else if (sql.startsWith("INSERT INTO ") && sql.contains(" SELECT ")) {
                String target = nameAfter(sql, "INSERT INTO ");
                String source = sql.substring(sql.lastIndexOf(" FROM ") + " FROM ".length()).trim();
                Table from = tables.get(source);
                Table to = tables.get(target);
                tables.put(target, new Table(to.playerIdType, from.rows));
            } else if (sql.startsWith("INSERT INTO " + MineClans.getSqlTableNames().getSchemaMigrations())) {
                applied.add((String) params[0]);
            } else if (sql.startsWith("RENAME TABLE ")) {
                rename(sql.substring("RENAME TABLE ".length()));
            }
            return 1;
        }

        /** MySQL applies a multi-table RENAME as one unit: every source moves, or none does. */
        private void rename(String pairs) throws SQLException {
            Map<String, String> moves = new LinkedHashMap<>();
            for (String pair : pairs.split(",")) {
                String[] parts = pair.trim().split(" TO ");
                moves.put(parts[0], parts[1]);
            }
            for (String from : moves.keySet()) {
                if (!tables.containsKey(from)) {
                    throw new SQLException("Table '" + from + "' doesn't exist");
                }
            }
            Map<String, Table> taken = new LinkedHashMap<>();
            for (String from : moves.keySet()) {
                taken.put(moves.get(from), tables.remove(from));
            }
            tables.putAll(taken);
        }

        private ResultSet countRows(String sql) throws SQLException {
            log.add(sql);
            String name = sql.substring("SELECT COUNT(*) FROM ".length()).trim();
            Table table = tables.get(name);
            if (table == null) {
                throw new SQLException("Table '" + name + "' doesn't exist");
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("1", (long) table.rows);
            return rows(one(row));
        }

        /** Answers the schema migration lookup: one row when the id is applied. */
        ResultSet applied(String migrationId) {
            return rows(applied.contains(migrationId) ? one(new LinkedHashMap<String, Object>()) : none());
        }

        int count(String fragment) {
            int n = 0;
            for (String sql : log) {
                if (sql.contains(fragment)) {
                    n++;
                }
            }
            return n;
        }

        private static String nameAfter(String sql, String prefix) {
            String rest = sql.substring(prefix.length());
            int end = rest.indexOf(' ');
            return end < 0 ? rest : rest.substring(0, end);
        }

        private static List<Map<String, Object>> one(Map<String, Object> row) {
            List<Map<String, Object>> list = new ArrayList<>();
            list.add(row);
            return list;
        }

        private static List<Map<String, Object>> none() {
            return new ArrayList<>();
        }

        /** A forward-only result set over the given rows. Columns are read by label or by 1-based index. */
        static ResultSet rows(List<Map<String, Object>> rows) {
            final int[] cursor = {-1};
            return proxy(ResultSet.class, (p, m, a) -> {
                switch (m.getName()) {
                    case "next": cursor[0]++; return cursor[0] < rows.size();
                    case "getString": return String.valueOf(rows.get(cursor[0]).get((String) a[0]));
                    case "getLong": return ((Long) new ArrayList<>(rows.get(cursor[0]).values()).get((Integer) a[0] - 1));
                    case "close": return null;
                    default: return housekeeping(p, m, a);
                }
            });
        }

        private static Object housekeeping(Object proxy, Method m, Object[] a) {
            switch (m.getName()) {
                case "close": return null;
                case "toString": return "fake";
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == a[0];
                default: throw new UnsupportedOperationException(m.getName());
            }
        }

        @SuppressWarnings("unchecked")
        static <T> T proxy(Class<T> type, InvocationHandler handler) {
            return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
        }
    }

    /** A provider whose database calls go to the fake. MySQL behaviour: isSqlite is false. */
    static final class FakeProvider extends DatabaseProvider {
        final FakeDb db;

        FakeProvider(FakeDb db) {
            super(DatabaseSettings.sqlite(new File(System.getProperty("java.io.tmpdir")), "unused.db"), null, LOGGER);
            this.db = db;
        }

        /** The constructor calls initialize(); skip it so no pool or real database is opened. */
        @Override
        public void initialize() {
        }

        @Override
        public boolean isSqlite() {
            return false;
        }

        @Override
        public Connection getConnection() {
            return FakeDb.proxy(Connection.class, (p, m, a) -> {
                switch (m.getName()) {
                    case "createStatement": return db.statement();
                    case "getMetaData": return db.metaData();
                    case "close": return null;
                    default: throw new UnsupportedOperationException(m.getName());
                }
            });
        }

        @Override
        public int executeUpdateQuery(String query, Object... params) {
            try {
                return db.execute(query, params);
            } catch (SQLException e) {
                throw new DatabaseException("executeUpdateQuery", "SQL error: " + e.getMessage(), e);
            }
        }

        @Override
        public void executeSelectQuery(String query, ResultSetProcessor task, Object... params) {
            db.log.add(query);
            try {
                task.run(db.applied((String) params[0]));
            } catch (SQLException e) {
                throw new DatabaseException("executeSelectQuery", e.getMessage(), e);
            }
        }
    }

    /** Players table still on the old TEXT key, with the given rows. */
    private static FakeDb legacyPlayers(int rows) {
        FakeDb db = new FakeDb();
        db.tables.put(MineClans.getSqlTableNames().getPlayers(), new FakeDb.Table("TEXT", rows));
        return db;
    }

    private static DatabaseMigrationRunner runner(FakeProvider provider) {
        return new DatabaseMigrationRunner(provider, LOGGER);
    }

    private static DatabaseMigrationRunner.Step playersStep(DatabaseMigrationRunner runner) {
        for (DatabaseMigrationRunner.Step step : runner.steps()) {
            if (STEP_ID.equals(step.id)) {
                return step;
            }
        }
        fail("players step is missing");
        return null;
    }

    private static void runStep(FakeProvider provider) throws Exception {
        playersStep(runner(provider)).body.run();
    }

    private static String players() {
        return MineClans.getSqlTableNames().getPlayers();
    }

    @Test
    public void successIsOneAtomicRenameAndThenMarked() throws Exception {
        FakeDb db = legacyPlayers(3);
        FakeProvider provider = new FakeProvider(db);

        runStep(provider);

        FakeDb.Table players = db.tables.get(players());
        assertEquals("CHAR", players.playerIdType);
        assertEquals(3, players.rows);
        assertEquals("TEXT", db.tables.get(backup()).playerIdType);
        assertFalse(db.tables.containsKey(shadow()));
        assertEquals(1, db.count("RENAME TABLE "));
        String rename = null;
        for (String sql : db.log) {
            if (sql.startsWith("RENAME TABLE ")) {
                rename = sql;
            }
        }
        assertEquals("RENAME TABLE " + players() + " TO " + backup() + ", " + shadow() + " TO " + players(), rename);
        assertTrue(db.applied.contains(STEP_ID));
    }

    @Test
    public void copyFailureKeepsOriginalDropsShadowAndIsNotMarked() throws Exception {
        FakeDb db = legacyPlayers(3);
        db.failOn = "INSERT INTO " + shadow();
        FakeProvider provider = new FakeProvider(db);

        try {
            runStep(provider);
            fail("the copy failure must reach the runner");
        } catch (DatabaseException expected) {
            // the runner turns this into a severe log and a stop
        }

        assertEquals("TEXT", db.tables.get(players()).playerIdType);
        assertEquals(3, db.tables.get(players()).rows);
        assertFalse(db.tables.containsKey(shadow()));
        assertFalse(db.tables.containsKey(backup()));
        assertEquals(0, db.count("RENAME TABLE "));
        assertTrue(db.count("DROP TABLE IF EXISTS " + shadow()) >= 1);
        assertFalse(db.applied.contains(STEP_ID));
    }

    @Test
    public void renameFailureKeepsOriginalDropsShadowAndIsNotMarked() throws Exception {
        FakeDb db = legacyPlayers(3);
        db.failOn = "RENAME TABLE";
        FakeProvider provider = new FakeProvider(db);

        try {
            runStep(provider);
            fail("the rename failure must reach the runner");
        } catch (SQLException expected) {
            // the statement error is rethrown as is
        }

        assertEquals("TEXT", db.tables.get(players()).playerIdType);
        assertEquals(3, db.tables.get(players()).rows);
        assertFalse(db.tables.containsKey(backup()));
        assertFalse(db.tables.containsKey(shadow()));
        assertTrue(db.count("DROP TABLE IF EXISTS " + shadow()) >= 1);
        assertFalse(db.applied.contains(STEP_ID));
    }

    @Test
    public void leftoverShadowFromEarlierFailureIsRebuilt() throws Exception {
        FakeDb db = legacyPlayers(3);
        db.tables.put(shadow(), new FakeDb.Table("CHAR", 1));
        FakeProvider provider = new FakeProvider(db);

        runStep(provider);

        assertEquals("CHAR", db.tables.get(players()).playerIdType);
        assertEquals(3, db.tables.get(players()).rows);
        int drop = db.log.indexOf("DROP TABLE IF EXISTS " + shadow());
        int create = indexOfPrefix(db.log, "CREATE TABLE " + shadow() + " ");
        assertTrue("stale shadow must be dropped before it is rebuilt", drop >= 0 && drop < create);
        assertTrue(db.applied.contains(STEP_ID));
    }

    @Test
    public void backupWithOldKeyStopsForAHumanAndIsNotMarked() throws Exception {
        FakeDb db = legacyPlayers(3);
        db.tables.put(backup(), new FakeDb.Table("TEXT", 3));
        FakeProvider provider = new FakeProvider(db);

        try {
            runStep(provider);
            fail("a backup next to an old-key table must stop the step");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("Manual intervention"));
        }

        assertEquals("TEXT", db.tables.get(players()).playerIdType);
        assertEquals(0, db.count("RENAME TABLE "));
        assertEquals(0, db.count("DROP TABLE"));
        assertFalse(db.applied.contains(STEP_ID));
    }

    @Test
    public void runMigrationsStopsAtTheFirstFailureAndNamesIt() {
        FakeDb db = new FakeDb();
        db.failOn = "CREATE TABLE " + MineClans.getSqlTableNames().getPlayerJoins() + " ";
        FakeProvider provider = new FakeProvider(db);

        runner(provider).runMigrations();

        assertFalse(db.applied.contains("2026_06_14_player_join_history_v1"));
        assertFalse(db.applied.contains("2026_06_14_marker_preferences_v1"));
        assertEquals(0, db.count("CREATE TABLE " + MineClans.getSqlTableNames().getMarkerPreferences()));
        assertTrue(db.applied.contains("2026_06_14_factions_rally_v2"));
    }

    private static int indexOfPrefix(List<String> log, String prefix) {
        for (int i = 0; i < log.size(); i++) {
            if (log.get(i).startsWith(prefix)) {
                return i;
            }
        }
        return -1;
    }
}
