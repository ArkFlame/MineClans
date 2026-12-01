package com.arkflame.mineclans.providers;

import java.io.File;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

/**
 * Immutable storage configuration for either SQLite or MySQL.
 */
public final class DatabaseSettings {
    private static final String DEFAULT_SQLITE_FILE = "mineclans.db";
    private static final String DEFAULT_HOST = "localhost";
    private static final int DEFAULT_PORT = 3306;
    private static final String DEFAULT_DATABASE = "mineclans";
    private static final String DEFAULT_USERNAME = "root";
    private static final String DEFAULT_PASSWORD = "";
    private static final int DEFAULT_POOL_SIZE = 10;

    private final DatabaseType type;
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final int poolSize;
    private final String description;
    private final File sqliteFile;

    private DatabaseSettings(DatabaseType type, String jdbcUrl, String username, String password,
            int poolSize, String description, File sqliteFile) {
        this.type = type;
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.poolSize = poolSize;
        this.description = description;
        this.sqliteFile = sqliteFile;
    }

    public static DatabaseSettings sqlite(File dataFolder, String fileName) {
        String name = (fileName == null || fileName.trim().isEmpty()) ? DEFAULT_SQLITE_FILE : fileName.trim();
        File file = new File(name);
        if (!file.isAbsolute()) {
            file = new File(dataFolder, name);
        }
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new DatabaseException("SQLite", "Could not create directory " + parent.getAbsolutePath());
        }
        return new DatabaseSettings(DatabaseType.SQLITE,
                "jdbc:sqlite:" + file.getAbsolutePath(),
                null, null, 4,
                "SQLite (" + file.getAbsolutePath() + ")",
                file);
    }

    public static DatabaseSettings mysql(String host, int port, String database, String username,
            String password, boolean useSsl, int poolSize) {
        String resolvedHost = (host == null || host.trim().isEmpty()) ? DEFAULT_HOST : host.trim();
        int resolvedPort = port > 0 ? port : DEFAULT_PORT;
        if (database == null || database.trim().isEmpty()) {
            throw new DatabaseException("MySQL",
                    "MySQL database name is empty. Set 'database.mysql.database' in config.yml.");
        }
        String url = "jdbc:mysql://" + resolvedHost + ":" + resolvedPort + "/" + database.trim()
                + "?useSSL=" + useSsl
                + "&allowPublicKeyRetrieval=true&useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC";
        String description = "MySQL (" + resolvedHost + ":" + resolvedPort + "/" + database.trim() + ")";
        return new DatabaseSettings(DatabaseType.MYSQL, url,
                username == null ? DEFAULT_USERNAME : username,
                password == null ? DEFAULT_PASSWORD : password,
                poolSize > 0 ? poolSize : DEFAULT_POOL_SIZE, description, null);
    }

    public static DatabaseSettings mysqlUrl(String jdbcUrl, String username, String password, int poolSize) {
        if (jdbcUrl == null || jdbcUrl.trim().isEmpty()) {
            throw new DatabaseException("MySQL",
                    "MySQL JDBC URL is empty. Set 'database.mysql.url' or use host/port/database in config.yml.");
        }
        String description = "MySQL (" + jdbcUrl.trim() + ")";
        return new DatabaseSettings(DatabaseType.MYSQL, jdbcUrl.trim(),
                username == null ? DEFAULT_USERNAME : username,
                password == null ? DEFAULT_PASSWORD : password,
                poolSize > 0 ? poolSize : DEFAULT_POOL_SIZE, description, null);
    }

    public static DatabaseSettings fromConfig(ConfigWrapper config, File dataFolder) {
        DatabaseType type;
        if (config.contains("database.type")) {
            type = DatabaseType.parse(config.getString("database.type"));
        } else if (config.contains("mysql.enabled")) {
            type = config.getBoolean("mysql.enabled", false) ? DatabaseType.MYSQL : DatabaseType.SQLITE;
        } else {
            type = DatabaseType.SQLITE;
        }

        if (type.isSqlite()) {
            String fileName = config.getString("database.sqlite.file", DEFAULT_SQLITE_FILE);
            return sqlite(dataFolder, fileName);
        }

        String url = config.getString("database.mysql.url", null);
        if (url == null) {
            url = config.getString("mysql.url", null);
        }
        String username = config.getString("database.mysql.username",
                config.getString("mysql.username", DEFAULT_USERNAME));
        String password = config.getString("database.mysql.password",
                config.getString("mysql.password", DEFAULT_PASSWORD));
        int poolSize = config.getInt("database.mysql.pool-size", DEFAULT_POOL_SIZE);

        if (url != null && !url.trim().isEmpty()) {
            return mysqlUrl(url, username, password, poolSize);
        }

        String host = config.getString("database.mysql.host", DEFAULT_HOST);
        int port = config.getInt("database.mysql.port", DEFAULT_PORT);
        String database = config.getString("database.mysql.database", DEFAULT_DATABASE);
        boolean useSsl = config.getBoolean("database.mysql.use-ssl", false);
        return mysql(host, port, database, username, password, useSsl, poolSize);
    }

    public DatabaseType getType() {
        return type;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public int getPoolSize() {
        return poolSize;
    }

    public String getDescription() {
        return description;
    }

    public File getSqliteFile() {
        return sqliteFile;
    }
}
