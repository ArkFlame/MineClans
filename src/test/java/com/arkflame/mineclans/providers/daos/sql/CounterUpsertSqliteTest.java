package com.arkflame.mineclans.providers.daos.sql;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.sqlite.SQLiteConfig;

/**
 * Concurrent counter writes against a real SQLite file, one connection per thread, the way two database executor
 * threads would write. Without the shared lock the insert of a new key can hit the primary key and drop an increment.
 */
public class CounterUpsertSqliteTest {
    private static final int THREADS = 4;
    private static final int ROUNDS = 150;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @BeforeClass
    public static void loadDriver() throws ClassNotFoundException {
        Class.forName("org.sqlite.JDBC");
    }

    private String url() throws Exception {
        File file = folder.newFile("counters.db");
        return "jdbc:sqlite:" + file.getAbsolutePath();
    }

    private static Connection open(String url) throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.setBusyTimeout(30000);
        return DriverManager.getConnection(url, config.toProperties());
    }

    private static CounterUpsert.Sql sqlOn(Connection connection) {
        return (query, params) -> {
            try (PreparedStatement statement = connection.prepareStatement(query)) {
                for (int i = 0; i < params.length; i++) {
                    statement.setObject(i + 1, params[i]);
                }
                return statement.executeUpdate();
            } catch (SQLException failure) {
                throw new IllegalStateException(failure);
            }
        };
    }

    private static void createTable(String url) throws SQLException {
        try (Connection connection = open(url); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS kills (faction_id CHAR(36) NOT NULL,"
                    + " enemy_id CHAR(36) NOT NULL, kills BIGINT NOT NULL DEFAULT 0,"
                    + " PRIMARY KEY (faction_id, enemy_id))");
        }
    }

    private static long value(String url, String sql) throws SQLException {
        try (Connection connection = open(url); Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getLong(1) : -1L;
        }
    }

    /** Every thread adds one kill per round to the same pair; the lock must keep every increment. */
    @Test
    public void concurrentKillsOnOneKeyLoseNothing() throws Exception {
        String url = url();
        createTable(url);
        Object lock = new Object();
        String faction = "11111111-1111-1111-1111-111111111111";
        String enemy = "22222222-2222-2222-2222-222222222222";
        runConcurrently(url, lock, (sql, round) -> CounterUpsert.upsert(lock, sql,
                "UPDATE kills SET kills = kills + 1 WHERE faction_id = ? AND enemy_id = ?",
                new Object[] { faction, enemy },
                "INSERT INTO kills (faction_id, enemy_id, kills) VALUES (?, ?, 1)",
                new Object[] { faction, enemy }));
        assertEquals((long) THREADS * ROUNDS, value(url, "SELECT kills FROM kills WHERE faction_id = '" + faction
                + "' AND enemy_id = '" + enemy + "'"));
    }

    /** Threads race to create different keys and bump shared ones; the total must equal the number of writes. */
    @Test
    public void mixedNewAndExistingKeysKeepEveryIncrement() throws Exception {
        String url = url();
        createTable(url);
        Object lock = new Object();
        String shared = "33333333-3333-3333-3333-333333333333";
        runConcurrently(url, lock, (sql, round) -> {
            String fresh = String.format("%08d-0000-0000-0000-000000000000", round);
            CounterUpsert.upsert(lock, sql,
                    "UPDATE kills SET kills = kills + 1 WHERE faction_id = ? AND enemy_id = ?",
                    new Object[] { shared, fresh },
                    "INSERT INTO kills (faction_id, enemy_id, kills) VALUES (?, ?, 1)",
                    new Object[] { shared, fresh });
        });
        assertEquals((long) THREADS * ROUNDS, value(url, "SELECT SUM(kills) FROM kills WHERE faction_id = '"
                + shared + "'"));
    }

    /**
     * Every round creates a fresh key and all threads reach its insert at the same moment (a cyclic barrier per round),
     * so the update-then-insert race happens on every key. Each key must end at exactly THREADS.
     */
    @Test
    public void simultaneousFirstInsertOfEachKeyLosesNothing() throws Exception {
        String url = url();
        createTable(url);
        Object lock = new Object();
        CyclicBarrier barrier = new CyclicBarrier(THREADS);
        String faction = "44444444-4444-4444-4444-444444444444";
        runConcurrently(url, lock, (sql, round) -> {
            // Short wait: if one thread dies on a constraint error, the others must fail fast, not hang the run.
            barrier.await(5, TimeUnit.SECONDS);
            String enemy = String.format("%08d-0000-0000-0000-000000000000", round);
            CounterUpsert.upsert(lock, sql,
                    "UPDATE kills SET kills = kills + 1 WHERE faction_id = ? AND enemy_id = ?",
                    new Object[] { faction, enemy },
                    "INSERT INTO kills (faction_id, enemy_id, kills) VALUES (?, ?, 1)",
                    new Object[] { faction, enemy });
        });
        assertEquals((long) THREADS * ROUNDS, value(url, "SELECT SUM(kills) FROM kills WHERE faction_id = '"
                + faction + "'"));
        assertEquals(ROUNDS, value(url, "SELECT COUNT(*) FROM kills WHERE faction_id = '" + faction + "'"));
        assertEquals(THREADS, value(url, "SELECT MIN(kills) FROM kills WHERE faction_id = '" + faction + "'"));
        assertEquals(THREADS, value(url, "SELECT MAX(kills) FROM kills WHERE faction_id = '" + faction + "'"));
    }

    private interface Round {
        void run(CounterUpsert.Sql sql, int round) throws Exception;
    }

    private static void runConcurrently(String url, Object lock, Round round) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < THREADS; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try (Connection connection = open(url)) {
                        CounterUpsert.Sql sql = sqlOn(connection);
                        for (int r = 0; r < ROUNDS; r++) {
                            round.run(sql, r + 1);
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
