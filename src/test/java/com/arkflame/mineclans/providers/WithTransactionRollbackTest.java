package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * A transaction that fails part-way must roll back its earlier writes. A DatabaseException (a RuntimeException)
 * thrown by a DAO call inside the callback used to skip the rollback, and the finally block then restored
 * auto-commit, which commits the half-finished work.
 */
public class WithTransactionRollbackTest {
    private static final Logger LOGGER = Logger.getLogger("WithTransactionRollbackTest");

    private DatabaseExecutor executor;
    private File tempDir;
    private DatabaseProvider provider;

    @Before
    public void setUp() throws IOException {
        tempDir = Files.createTempDirectory("tx-rollback-test-").toFile();
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(tempDir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
        provider.executeUpdateQuery("CREATE TABLE tx_probe (v INTEGER NOT NULL)");
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
        }
        if (executor != null) {
            executor.shutdown();
        }
        File[] children = tempDir.listFiles();
        if (children != null) {
            for (File child : children) {
                child.delete();
            }
        }
        tempDir.delete();
    }

    @Test
    public void runtimeFailureInsideCallbackRollsBackEarlierWrites() {
        try {
            provider.withTransaction(conn -> {
                provider.executeUpdate(conn, "probe", "INSERT INTO tx_probe (v) VALUES (?)", 1);
                throw new DatabaseException("probe", "simulated failure after the first write");
            });
        } catch (DatabaseException expected) {
            // expected: the callback failed
        }
        assertEquals("the first write must be rolled back", 0, countRows());
    }

    @Test
    public void successfulCallbackCommitsItsWrites() {
        provider.withTransaction(conn -> {
            provider.executeUpdate(conn, "probe", "INSERT INTO tx_probe (v) VALUES (?)", 2);
            return null;
        });
        assertEquals(1, countRows());
    }

    private int countRows() {
        final int[] count = { 0 };
        provider.executeSelectQuery("SELECT COUNT(*) FROM tx_probe", new ResultSetProcessor() {
            @Override
            public void run(java.sql.ResultSet rows) throws java.sql.SQLException {
                if (rows.next()) {
                    count[0] = rows.getInt(1);
                }
            }
        });
        return count[0];
    }
}
