package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.SqlIndexes;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class FactionPlayerDAO {
    /** Stored lowercase copy of {@code name}; the lookup index for case-insensitive name searches. */
    public static final String NAME_LOWER_COLUMN = "name_lower";
    public static final String NAME_LOWER_INDEX = "idx_players_name_lower";

    private final DatabaseProvider provider;
    private final String tableName;

    private final String CREATE_TABLES_QUERY;
    private final String INSERT_PLAYER_QUERY;
    private final String SELECT_BY_ID_QUERY;
    private final String SELECT_BY_NAME_QUERY;
    private final String DELETE_PLAYER_QUERY;

    private final String UPDATE_FACTION_ID_QUERY;
    private final String CLEAR_FACTION_ID_QUERY;
    private final String UPDATE_JOIN_DATE_QUERY;
    private final String UPDATE_LAST_ACTIVE_QUERY;
    private final String UPDATE_NAME_QUERY;
    private final String UPDATE_KILLS_QUERY;
    private final String UPDATE_DEATHS_QUERY;
    private final String UPDATE_POWER_QUERY;
    private final String UPDATE_MAX_POWER_QUERY;
    private final String UPDATE_POWER_AND_MAX_POWER_QUERY;

    private boolean schemaChecked = false;

    public FactionPlayerDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.tableName = MineClans.getSqlTableNames().getPlayers();

        this.CREATE_TABLES_QUERY = "CREATE TABLE IF NOT EXISTS " + tableName + " (" +
                "player_id CHAR(36) NOT NULL PRIMARY KEY," +
                "faction_id CHAR(36) NULL," +
                "join_date " + provider.getDialect().timestampType() + " NULL," +
                "last_active " + provider.getDialect().timestampType() + " NULL," +
                "kills INT NOT NULL DEFAULT 0," +
                "deaths INT NOT NULL DEFAULT 0," +
                "power DOUBLE NOT NULL DEFAULT 1," +
                "max_power INT NOT NULL DEFAULT 10," +
                "name VARCHAR(16) NULL" +
                // name_lower and its index are added by DatabaseMigrationRunner.migratePlayerNameLowerV1,
                // which also covers tables created before the column existed.
                provider.getDialect().inlineIndexes(
                        "idx_players_faction_id (faction_id)", "idx_players_name (name)") +
                ")";

        this.INSERT_PLAYER_QUERY = "INSERT INTO " + tableName + " (player_id, faction_id, join_date, last_active, kills, deaths, power, max_power, name, name_lower) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                provider.getDialect().upsertClause("player_id",
                        "faction_id", "join_date", "last_active", "kills", "deaths", "name", "name_lower", "power", "max_power");

        this.SELECT_BY_ID_QUERY = "SELECT * FROM " + tableName + " WHERE player_id = ?";
        this.SELECT_BY_NAME_QUERY = "SELECT * FROM " + tableName + " WHERE " + NAME_LOWER_COLUMN + " = ?";
        this.DELETE_PLAYER_QUERY = "DELETE FROM " + tableName + " WHERE player_id = ?";

        this.UPDATE_FACTION_ID_QUERY = "UPDATE " + tableName + " SET faction_id = ? WHERE player_id = ?";
        this.CLEAR_FACTION_ID_QUERY = "UPDATE " + tableName + " SET faction_id = NULL WHERE faction_id = ?";
        this.UPDATE_JOIN_DATE_QUERY = "UPDATE " + tableName + " SET join_date = ? WHERE player_id = ?";
        this.UPDATE_LAST_ACTIVE_QUERY = "UPDATE " + tableName + " SET last_active = ? WHERE player_id = ?";
        this.UPDATE_NAME_QUERY = "UPDATE " + tableName + " SET name = ?, " + NAME_LOWER_COLUMN + " = ? WHERE player_id = ?";
        this.UPDATE_KILLS_QUERY = "UPDATE " + tableName + " SET kills = ? WHERE player_id = ?";
        this.UPDATE_DEATHS_QUERY = "UPDATE " + tableName + " SET deaths = ? WHERE player_id = ?";
        this.UPDATE_POWER_QUERY = "UPDATE " + tableName + " SET power = ? WHERE player_id = ?";
        this.UPDATE_MAX_POWER_QUERY = "UPDATE " + tableName + " SET max_power = ? WHERE player_id = ?";
        this.UPDATE_POWER_AND_MAX_POWER_QUERY = "UPDATE " + tableName + " SET power = ?, max_power = ? WHERE player_id = ?";
    }

    /** Lowercase key stored in {@code name_lower}. Null stays null so unnamed players never match. */
    static String nameLower(String name) {
        return name == null ? null : name.toLowerCase(Locale.ROOT);
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLES_QUERY);
        SqlIndexes.ensure(provider, tableName, "idx_players_faction_id", "(faction_id)");
        SqlIndexes.ensure(provider, tableName, "idx_players_name", "(name)");
    }

    public void insertOrUpdatePlayer(FactionPlayer player) {
        Faction faction = player.getFaction();
        provider.executeUpdateQuery(
                INSERT_PLAYER_QUERY,
                player.getPlayerId(),
                faction != null ? faction.getId() : null,
                player.getJoinDate(),
                player.getLastActive(),
                player.getKills(),
                player.getDeaths(),
                player.getPower(),
                player.getMaxPower(),
                player.getName(),
                nameLower(player.getName()));
    }

    public int insertPlayerIfAbsent(FactionPlayer player) {
        String query = "INSERT INTO " + tableName + " (player_id, faction_id, join_date, last_active, kills, deaths, power, max_power, name, name_lower) " +
                "SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM " + tableName + " WHERE player_id = ?)";
        UUID factionId = player.getFaction() != null ? player.getFaction().getId() : null;
        return provider.executeUpdateQuery(query,
                player.getPlayerId(),
                factionId,
                player.getJoinDate(),
                player.getLastActive(),
                player.getKills(),
                player.getDeaths(),
                player.getPower(),
                player.getMaxPower(),
                player.getName(),
                nameLower(player.getName()),
                player.getPlayerId().toString());
    }

    /** True when the player's stored clan is {@code factionId} right now. Read it on the database lane, inside a write. */
    public boolean isMemberOf(UUID playerId, UUID factionId) {
        final boolean[] member = { false };
        provider.executeSelectQuery("SELECT 1 FROM " + tableName + " WHERE player_id = ? AND faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        member[0] = resultSet != null && resultSet.next();
                    }
                }, playerId.toString(), factionId.toString());
        return member[0];
    }

    public int updateFactionId(UUID playerId, Optional<UUID> factionId) {
        return provider.executeUpdateQuery(UPDATE_FACTION_ID_QUERY,
                factionId.map(UUID::toString).orElse(null),
                playerId.toString());
    }

    /** Unlinks every player row that still points at the clan, members or not. Used when the clan is disbanded. */
    public int clearFactionId(UUID factionId) {
        return provider.executeUpdateQuery(CLEAR_FACTION_ID_QUERY, factionId.toString());
    }

    public int updateJoinDate(UUID playerId, Date joinDate) {
        return provider.executeUpdateQuery(UPDATE_JOIN_DATE_QUERY, joinDate, playerId.toString());
    }

    public int updateLastActive(UUID playerId, Date lastActive) {
        return provider.executeUpdateQuery(UPDATE_LAST_ACTIVE_QUERY, lastActive, playerId.toString());
    }

    public int updateName(UUID playerId, String name) {
        return provider.executeUpdateQuery(UPDATE_NAME_QUERY, name, nameLower(name), playerId.toString());
    }

    public int updateKills(UUID playerId, int kills) {
        return provider.executeUpdateQuery(UPDATE_KILLS_QUERY, kills, playerId.toString());
    }

    public int updateDeaths(UUID playerId, int deaths) {
        return provider.executeUpdateQuery(UPDATE_DEATHS_QUERY, deaths, playerId.toString());
    }

    public int updatePower(UUID playerId, double power) {
        return provider.executeUpdateQuery(UPDATE_POWER_QUERY, power, playerId.toString());
    }

    public int updateMaxPower(UUID playerId, int maxPower) {
        return provider.executeUpdateQuery(UPDATE_MAX_POWER_QUERY, maxPower, playerId.toString());
    }

    public int updatePowerAndMaxPower(UUID playerId, double power, int maxPower) {
        return provider.executeUpdateQuery(UPDATE_POWER_AND_MAX_POWER_QUERY, power, maxPower, playerId.toString());
    }

    public FactionPlayer getPlayerById(UUID playerId, FactionPlayer factionPlayer) {
        provider.executeSelectQuery(SELECT_BY_ID_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet != null && resultSet.next()) {
                            extractPlayerFromResultSet(resultSet, factionPlayer);
                        }
                    }
                }, playerId.toString());
        return factionPlayer;
    }

    public FactionPlayer getPlayerByName(String name, FactionPlayer factionPlayer) {
        provider.executeSelectQuery(SELECT_BY_NAME_QUERY,
                new ResultSetProcessor() {
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet != null && resultSet.next()) {
                            extractPlayerFromResultSet(resultSet, factionPlayer);
                        }
                    };
                },
                nameLower(name));
        return factionPlayer;
    }

    private FactionPlayer extractPlayerFromResultSet(ResultSet resultSet, FactionPlayer player) throws SQLException {
        player.setId(UUID.fromString(resultSet.getString("player_id")));
        player.setFactionId(resultSet.getString("faction_id"));
        player.setJoinDate(resultSet.getTimestamp("join_date"));
        player.setLastActive(resultSet.getTimestamp("last_active"));
        player.setKills(resultSet.getInt("kills"));
        player.setDeaths(resultSet.getInt("deaths"));
        player.setName(resultSet.getString("name"));

        try {
            player.setMaxPower(resultSet.getInt("max_power"));
            player.setPower(resultSet.getDouble("power"));
        } catch (SQLException e) {
            player.setMaxPower(10);
            player.setPower(1);
        }

        return player;
    }

    public void deletePlayer(UUID playerId) {
        provider.executeUpdateQuery(DELETE_PLAYER_QUERY, playerId);
    }
}
