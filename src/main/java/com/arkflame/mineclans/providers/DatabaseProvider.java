package com.arkflame.mineclans.providers;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.ChestDAO;
import com.arkflame.mineclans.providers.daos.sql.UpgradeDAO;
import com.arkflame.mineclans.providers.daos.sql.UpgradeRefundDAO;
import com.arkflame.mineclans.providers.daos.sql.ClaimedChunksDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionJoinHistoryDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.daos.sql.InvitedDAO;
import com.arkflame.mineclans.providers.daos.sql.MemberDAO;
import com.arkflame.mineclans.providers.daos.sql.MarkerPreferenceDAO;
import com.arkflame.mineclans.providers.daos.sql.RanksDAO;
import com.arkflame.mineclans.providers.daos.sql.RelationsDAO;
import com.arkflame.mineclans.providers.daos.sql.QuestDAO;
import com.arkflame.mineclans.providers.daos.sql.PerkDAO;
import com.arkflame.mineclans.providers.daos.sql.ClanProgressDAO;
import com.arkflame.mineclans.providers.daos.sql.BankLogDAO;
import com.arkflame.mineclans.providers.daos.sql.WarDAO;
import com.arkflame.mineclans.providers.daos.sql.WarHistoryDAO;
import com.arkflame.mineclans.providers.daos.sql.WarKillDAO;
import com.arkflame.mineclans.providers.daos.sql.ScoreDAO;
import com.arkflame.mineclans.providers.dialect.MySqlDialect;
import com.arkflame.mineclans.providers.dialect.SqlDialect;
import com.arkflame.mineclans.providers.dialect.SqliteDialect;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

public class DatabaseProvider {
    private final AtomicLong mainThreadWarningCount = new AtomicLong();
    private HikariConfig config;
    private HikariDataSource dataSource = null;

    private ChestDAO chestDAO;
    private final UpgradeDAO upgradeDAO;
    private final UpgradeRefundDAO upgradeRefundDAO;
    private FactionDAO factionDAO;
    private FactionPlayerDAO factionPlayerDAO;
    private InvitedDAO invitedDAO;
    private MemberDAO memberDAO;
    private RanksDAO ranksDAO;
    private RelationsDAO relationsDAO;
    private ScoreDAO scoreDAO;
    private ClaimedChunksDAO claimedChunksDAO;
    private FactionJoinHistoryDAO factionJoinHistoryDAO;
    private MarkerPreferenceDAO markerPreferenceDAO;
    private QuestDAO questDAO;
    private com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO clanTaskDAO;
    private PerkDAO perkDAO;
    private ClanProgressDAO clanProgressDAO;
    private BankLogDAO bankLogDAO;
    private WarKillDAO warKillDAO;
    private com.arkflame.mineclans.providers.daos.sql.PlaytimeDAO playtimeDAO;
    private com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO claimTrustDAO;
    private com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO clanAchievementDAO;
    private com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO playerLoginStreakDAO;
    private WarDAO warDAO;
    private WarHistoryDAO warHistoryDAO;

    private boolean connected = false;
    private final DatabaseSettings settings;
    private final SqlDialect dialect;
    private final DatabaseExecutor databaseExecutor;
    private final Logger logger;

    public DatabaseProvider(DatabaseSettings settings, DatabaseExecutor databaseExecutor, Logger logger) {
        this.settings = settings;
        this.databaseExecutor = databaseExecutor;
        this.logger = logger;
        this.dialect = settings.getType().isSqlite() ? new SqliteDialect() : new MySqlDialect();

        chestDAO = new ChestDAO(this);
        upgradeDAO = new UpgradeDAO(this);
        upgradeRefundDAO = new UpgradeRefundDAO(this);
        factionDAO = new FactionDAO(this);
        factionPlayerDAO = new FactionPlayerDAO(this);
        invitedDAO = new InvitedDAO(this);
        memberDAO = new MemberDAO(this);
        ranksDAO = new RanksDAO(this);
        relationsDAO = new RelationsDAO(this);
        scoreDAO = new ScoreDAO(this);
        claimedChunksDAO = new ClaimedChunksDAO(this);
        factionJoinHistoryDAO = new FactionJoinHistoryDAO(this);
        markerPreferenceDAO = new MarkerPreferenceDAO(this);
        questDAO = new QuestDAO(this);
        clanTaskDAO = new com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO(this);
        perkDAO = new PerkDAO(this);
        clanProgressDAO = new ClanProgressDAO(this);
        bankLogDAO = new BankLogDAO(this);
        warKillDAO = new WarKillDAO(this);
        playtimeDAO = new com.arkflame.mineclans.providers.daos.sql.PlaytimeDAO(this);
        claimTrustDAO = new com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO(this);
        clanAchievementDAO = new com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO(this);
        playerLoginStreakDAO = new com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO(this);
        warDAO = new WarDAO(this);
        warHistoryDAO = new WarHistoryDAO(this);

        generateHikariConfig();

        initialize();
    }

    public void close() {
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
    }

    public void generateHikariConfig() {
        config = new HikariConfig();
        if (settings.getType().isSqlite()) {
            org.sqlite.SQLiteDataSource ds = new org.sqlite.SQLiteDataSource();
            ds.setUrl("jdbc:sqlite:" + settings.getSqliteFile().getAbsolutePath());
            ds.setBusyTimeout(5000);
            ds.setEnforceForeignKeys(true);
            ds.setJournalMode("WAL");
            config.setDataSource(ds);
            config.setMaximumPoolSize(4);
            config.setMinimumIdle(1);
            config.setConnectionTestQuery("SELECT 1");
            config.setPoolName("MineClans-SQLite");
        } else {
            try {
                Class.forName("com.mysql.cj.jdbc.Driver");
            } catch (ClassNotFoundException e) {
                throw new DatabaseException("MySQL", "MySQL JDBC driver is not available", e);
            }
            config.setJdbcUrl(settings.getJdbcUrl());
            config.setUsername(settings.getUsername());
            config.setPassword(settings.getPassword());
            int poolSize = settings.getPoolSize();
            config.setMaximumPoolSize(poolSize);
            config.setMinimumIdle(Math.min(2, poolSize));
            config.setConnectionTestQuery("SELECT 1");
            config.setPoolName("MineClans-MySQL");
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        }
    }

    public ChestDAO getChestDAO() {
        return chestDAO;
    }

    public UpgradeRefundDAO getUpgradeRefundDAO() {
        return upgradeRefundDAO;
    }

    public UpgradeDAO getUpgradeDAO() {
        return upgradeDAO;
    }

    public FactionDAO getFactionDAO() {
        return factionDAO;
    }

    public MemberDAO getMemberDAO() {
        return memberDAO;
    }

    public InvitedDAO getInvitedDAO() {
        return invitedDAO;
    }

    public RelationsDAO getRelationsDAO() {
        return relationsDAO;
    }

    public ScoreDAO getScoreDAO() {
        return scoreDAO;
    }

    public RanksDAO getRanksDAO() {
        return ranksDAO;
    }

    public FactionPlayerDAO getFactionPlayerDAO() {
        return factionPlayerDAO;
    }

    public boolean isConnected() {
        return connected;
    }

    public DatabaseType getType() {
        return settings.getType();
    }

    public SqlDialect getDialect() {
        return dialect;
    }

    public DatabaseSettings getSettings() {
        return settings;
    }

    public boolean isSqlite() {
        return settings.getType().isSqlite();
    }

    public void createTables() {
        DatabaseMigrationRunner runner = new DatabaseMigrationRunner(this, logger);
        runner.runMigrations();

        chestDAO.createTable();
        memberDAO.createTable();
        factionDAO.createTable();
        invitedDAO.createTable();
        try {
            runner.migrateInviteExpiry();
        } catch (SQLException e) {
            throw new DatabaseException("Invite expiry migration", e.getMessage(), e);
        }
        relationsDAO.createTable();
        ranksDAO.createTable();
        factionPlayerDAO.createTable();
        try {
            runner.migratePlayerNameLowerV1();
        } catch (SQLException e) {
            throw new DatabaseException("Player name_lower migration", e.getMessage(), e);
        }
        scoreDAO.createTable();
        claimedChunksDAO.createTable();
        questDAO.createTable();
        clanTaskDAO.createTable();
        perkDAO.createTable();
        clanProgressDAO.createTable();
        bankLogDAO.createTable();
        warKillDAO.createTable();
        warDAO.createTable();
        warHistoryDAO.createTable();
        runner.migrateHotPathIndexes();
        runner.migrateFeatureKeyWidthV1();
        runner.migrateWarHistoryIndexesV1();
    }

    public void initialize() {
        try {
            this.dataSource = new HikariDataSource(config);

            try (Connection conn = dataSource.getConnection()) {
                DatabaseMetaData metaData = conn.getMetaData();
                String productName = metaData.getDatabaseProductName();
                String productVersion = metaData.getDatabaseProductVersion();
                logger.info("Database product: " + productName + " " + productVersion);

                String lower = productName == null ? "" : productName.toLowerCase();
                if (settings.getType().isSqlite()) {
                    if (!lower.contains("sqlite")) {
                        throw new DatabaseException("SQLite initialization",
                                "Unsupported database product: " + productName + ". Expected SQLite.");
                    }
                } else if (!lower.contains("mysql") && !lower.contains("mariadb") && !lower.contains("tidb")) {
                    throw new DatabaseException("MySQL initialization",
                            "Unsupported database product: " + productName
                                    + ". Only MySQL, MariaDB, and TiDB are supported.");
                }
            }

            createTables();
            this.connected = true;
        } catch (DatabaseException e) {
            close();
            throw e;
        } catch (Exception e) {
            close();
            throw new DatabaseException(settings.getType() + " initialization",
                    "Failed to initialize " + settings.getType() + " database: " + e.getMessage(), e);
        }
    }

    public long getMainThreadWarningCount() {
        return mainThreadWarningCount.get();
    }

    public int executeUpdateQuery(String query, Object... params) {
        if (MineClans.isServerTickThread() && logger != null) {
            mainThreadWarningCount.incrementAndGet();
            logger.severe("WARNING: This method should not be called from the main thread.");
            new Exception().printStackTrace();
        }
        if (dataSource == null) {
            throw new DatabaseException("executeUpdateQuery", "Data source is null");
        }
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(query)) {
            SqlParameterBinder.bind(statement, query, params);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("executeUpdateQuery", "SQL error: " + e.getMessage(), e);
        }
    }

    public void executeStatements(List<String> statements) {
        if (statements == null) {
            return;
        }
        for (String statement : statements) {
            if (statement != null && !statement.trim().isEmpty()) {
                executeUpdateQuery(statement);
            }
        }
    }

    public void executeSelectQuery(String query, ResultSetProcessor task, Object... params) {
        if (MineClans.isServerTickThread() && logger != null) {
            mainThreadWarningCount.incrementAndGet();
            logger.severe("WARNING: This method should not be called from the main thread.");
            new Exception().printStackTrace();
        }
        if (dataSource == null) {
            return;
        }
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(query)) {
            SqlParameterBinder.bind(statement, query, params);
            try (ResultSet result = statement.executeQuery()) {
                task.run(result);
            }
        } catch (SQLException e) {
            throw new DatabaseException("executeSelectQuery", "SQL error: " + e.getMessage(), e);
        }
    }

    public Connection getConnection() throws SQLException {
        if (dataSource == null) {
            throw new SQLException("Data source is null");
        }
        return dataSource.getConnection();
    }

    public int executeUpdate(Connection connection, String operation, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            SqlParameterBinder.bind(statement, sql, params);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException(operation, "SQL error: " + e.getMessage(), e);
        }
    }

    public <T> T executeQuery(Connection connection, String operation, String sql, ResultSetMapper<T> mapper,
            Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            SqlParameterBinder.bind(statement, sql, params);
            try (ResultSet result = statement.executeQuery()) {
                return mapper.map(result);
            }
        } catch (SQLException e) {
            throw new DatabaseException(operation, "SQL error: " + e.getMessage(), e);
        }
    }

    public <T> T withTransaction(DatabaseTransaction<T> transaction) {
        try (Connection connection = getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            try {
                connection.setAutoCommit(false);
                T result = transaction.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException e) {
                rollbackAfterFailure(connection, e);
                throw new DatabaseException("withTransaction", "Transaction failed: " + e.getMessage(), e);
            } catch (RuntimeException e) {
                // DAO calls throw DatabaseException, which is unchecked: roll back here too, or the finally below
                // restores auto-commit and commits the half-finished work.
                rollbackAfterFailure(connection, e);
                throw e;
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (SQLException e) {
            throw new DatabaseException("withTransaction", "Failed to get connection: " + e.getMessage(), e);
        }
    }

    private static void rollbackAfterFailure(Connection connection, Exception cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            cause.addSuppressed(rollbackFailure);
        }
    }

    public ClaimedChunksDAO getClaimedChunksDAO() {
        return claimedChunksDAO;
    }

    public FactionJoinHistoryDAO getFactionJoinHistoryDAO() {
        return factionJoinHistoryDAO;
    }

    public MarkerPreferenceDAO getMarkerPreferenceDAO() {
        return markerPreferenceDAO;
    }

    public com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO getClanTaskDAO() {
        return clanTaskDAO;
    }

    public QuestDAO getQuestDAO() {
        return questDAO;
    }

    public PerkDAO getPerkDAO() {
        return perkDAO;
    }

    public ClanProgressDAO getClanProgressDAO() {
        return clanProgressDAO;
    }

    public BankLogDAO getBankLogDAO() {
        return bankLogDAO;
    }

    public com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO getClanAchievementDAO() {
        return clanAchievementDAO;
    }

    public com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO getPlayerLoginStreakDAO() {
        return playerLoginStreakDAO;
    }

    public com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO getClaimTrustDAO() {
        return claimTrustDAO;
    }

    public com.arkflame.mineclans.providers.daos.sql.PlaytimeDAO getPlaytimeDAO() {
        return playtimeDAO;
    }

    public WarKillDAO getWarKillDAO() {
        return warKillDAO;
    }

    public WarDAO getWarDAO() {
        return warDAO;
    }

    public WarHistoryDAO getWarHistoryDAO() {
        return warHistoryDAO;
    }

    public DatabaseExecutor getDatabaseExecutor() {
        return databaseExecutor;
    }

    @FunctionalInterface
    public interface ResultSetMapper<T> {
        T map(ResultSet resultSet) throws SQLException;
    }
}
