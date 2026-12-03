package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.arkflame.mineclans.MineClans.SqlTableNames;

/** Two table prefixes in one SQLite file must each get their own indexes, and legacy names must not duplicate. */
public class SqlIndexesTest {
    private static final String LEGACY = "idx_members_member_id";
    private static final String COLUMNS = "(member_id)";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private Connection connection;

    @Before
    public void open() throws Exception {
        Class.forName("org.sqlite.JDBC");
        File file = folder.newFile("shared.db");
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
    }

    @After
    public void close() throws Exception {
        connection.close();
    }

    private void createMembers(String table) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " (member_id CHAR(36) NOT NULL)");
        }
    }

    private Set<String> indexesOn(String table) throws Exception {
        return SqlIndexes.indexNames(connection, table);
    }

    @Test
    public void prefixedNameIncludesThePrefix() {
        SqlTableNames alpha = SqlTableNames.fromPrefix("alpha");
        assertEquals("alpha", alpha.getPrefix());
        assertEquals("alpha_idx_members_member_id", SqlIndexes.name(alpha, LEGACY));
    }

    @Test
    public void twoPrefixesInOneFileGetTheirOwnIndexes() throws Exception {
        SqlTableNames alpha = SqlTableNames.fromPrefix("alpha");
        SqlTableNames beta = SqlTableNames.fromPrefix("beta");
        createMembers(alpha.getMembers());
        createMembers(beta.getMembers());

        assertTrue(SqlIndexes.ensure(connection, alpha.getMembers(), SqlIndexes.name(alpha, LEGACY), LEGACY, COLUMNS));
        // Before the prefix, the second table's CREATE INDEX IF NOT EXISTS was skipped by the global name.
        assertTrue(SqlIndexes.ensure(connection, beta.getMembers(), SqlIndexes.name(beta, LEGACY), LEGACY, COLUMNS));

        assertTrue(indexesOn(alpha.getMembers()).contains("alpha_idx_members_member_id"));
        assertTrue(indexesOn(beta.getMembers()).contains("beta_idx_members_member_id"));
    }

    @Test
    public void rerunningCreatesNothing() throws Exception {
        SqlTableNames alpha = SqlTableNames.fromPrefix("alpha");
        createMembers(alpha.getMembers());
        assertTrue(SqlIndexes.ensure(connection, alpha.getMembers(), SqlIndexes.name(alpha, LEGACY), LEGACY, COLUMNS));
        assertFalse(SqlIndexes.ensure(connection, alpha.getMembers(), SqlIndexes.name(alpha, LEGACY), LEGACY, COLUMNS));
        assertEquals(1, countIndexes(alpha.getMembers()));
    }

    @Test
    public void legacyUnprefixedIndexIsRecognisedAndNotDuplicated() throws Exception {
        SqlTableNames alpha = SqlTableNames.fromPrefix("alpha");
        createMembers(alpha.getMembers());
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE INDEX " + LEGACY + " ON " + alpha.getMembers() + " " + COLUMNS);
        }
        assertFalse(SqlIndexes.ensure(connection, alpha.getMembers(), SqlIndexes.name(alpha, LEGACY), LEGACY, COLUMNS));
        assertEquals(1, countIndexes(alpha.getMembers()));
    }

    @Test
    public void legacyNameOnAnotherTableDoesNotBlockThisPrefix() throws Exception {
        SqlTableNames alpha = SqlTableNames.fromPrefix("alpha");
        SqlTableNames beta = SqlTableNames.fromPrefix("beta");
        createMembers(alpha.getMembers());
        createMembers(beta.getMembers());
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE INDEX " + LEGACY + " ON " + alpha.getMembers() + " " + COLUMNS);
        }
        assertTrue(SqlIndexes.ensure(connection, beta.getMembers(), SqlIndexes.name(beta, LEGACY), LEGACY, COLUMNS));
        assertEquals(1, countIndexes(beta.getMembers()));
    }

    private int countIndexes(String table) throws Exception {
        return indexesOn(table).size();
    }
}
