package com.arkflame.mineclans.providers;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import com.arkflame.mineclans.MineClans;

/**
 * Creates the plugin's non-key indexes. SQLite index names are global to the database file, so every name
 * starts with the configured table prefix: two prefixes can share one file without the second silently
 * skipping its index (a clash that {@code CREATE INDEX IF NOT EXISTS} would hide).
 *
 * <p>Installs made before the prefix was added have the same index under the old, unprefixed name. Before
 * creating anything, the table's existing indexes are checked under both names, so nothing is duplicated.
 */
public final class SqlIndexes {
    private SqlIndexes() {
    }

    /** The prefixed index name for a legacy name such as {@code idx_members_member_id}. */
    public static String name(MineClans.SqlTableNames names, String legacyName) {
        return names.getPrefix() + "_" + legacyName;
    }

    /** Creates the index on the configured prefix's names. See {@link #ensure(Connection, String, String, String, String)}. */
    public static void ensure(DatabaseProvider provider, String table, String legacyName, String columns) {
        MineClans.SqlTableNames names = MineClans.getSqlTableNames();
        try (Connection connection = provider.getConnection()) {
            ensure(connection, table, name(names, legacyName), legacyName, columns);
        } catch (SQLException error) {
            throw new DatabaseException("Index " + legacyName, error.getMessage(), error);
        }
    }

    /**
     * Creates {@code indexName} on {@code table} unless the table already has an index under that name or under
     * {@code legacyName}. {@code columns} is the parenthesised column list, for example {@code (member_id)}.
     *
     * @return true when an index was created
     */
    public static boolean ensure(Connection connection, String table, String indexName, String legacyName,
            String columns) throws SQLException {
        Set<String> existing = indexNames(connection, table);
        if (existing.contains(indexName.toLowerCase(Locale.ROOT))
                || (legacyName != null && existing.contains(legacyName.toLowerCase(Locale.ROOT)))) {
            return false;
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE INDEX " + indexName + " ON " + table + " " + columns);
        }
        return true;
    }

    /** Lower-cased names of every index on the table, as the driver reports them. */
    static Set<String> indexNames(Connection connection, String table) throws SQLException {
        Set<String> names = new HashSet<>();
        DatabaseMetaData meta = connection.getMetaData();
        try (ResultSet rows = meta.getIndexInfo(null, null, table, false, false)) {
            while (rows.next()) {
                String name = rows.getString("INDEX_NAME");
                if (name != null) {
                    names.add(name.toLowerCase(Locale.ROOT));
                }
            }
        }
        return names;
    }
}
