package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class RanksDAO {
    /** Rank names the table holds that this build does not know; each is logged once. */
    private static final Set<String> UNKNOWN_RANKS = ConcurrentHashMap.newKeySet();

    protected final String CREATE_TABLE_QUERY;

    protected final String INSERT_OR_UPDATE_RANK_QUERY;

    protected final String SELECT_RANK_BY_PLAYER_ID_QUERY;

    protected final String SELECT_ALL_RANKS_QUERY;

    protected final String DELETE_RANK_BY_PLAYER_ID_QUERY;

    protected final String DELETE_RANKS_BY_FACTION_QUERY;

    private final DatabaseProvider provider;

    public RanksDAO(DatabaseProvider provider) {
        this.provider = provider;
        MineClans.SqlTableNames names = MineClans.getSqlTableNames();
        String ranks = names.getRanks();
        String members = names.getMembers();

        this.CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + ranks + " (" +
                "player_id VARCHAR(36) PRIMARY KEY," +
                "player_rank VARCHAR(255) NOT NULL)";
        this.INSERT_OR_UPDATE_RANK_QUERY = "INSERT INTO " + ranks + " (player_id, player_rank) VALUES (?, ?) " +
                provider.getDialect().upsertClause("player_id", "player_rank");
        this.SELECT_RANK_BY_PLAYER_ID_QUERY = "SELECT player_rank FROM " + ranks + " WHERE player_id = ?";
        this.SELECT_ALL_RANKS_QUERY = "SELECT player_id, player_rank FROM " + ranks;
        this.DELETE_RANK_BY_PLAYER_ID_QUERY = "DELETE FROM " + ranks + " WHERE player_id = ?";
        this.DELETE_RANKS_BY_FACTION_QUERY = "DELETE FROM " + ranks + " WHERE player_id IN (SELECT member_id FROM " + members + " WHERE faction_id = ?)";
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLE_QUERY);
    }

    public void setRank(UUID playerId, Rank rank) {
        provider.executeUpdateQuery(INSERT_OR_UPDATE_RANK_QUERY, playerId.toString(), rank.toString());
    }

    public Rank getRank(UUID playerId) {
        final AtomicReference<Rank> rank = new AtomicReference<>(null);
        provider.executeSelectQuery(SELECT_RANK_BY_PLAYER_ID_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null && resultSet.next()) {
                    String rankStr = resultSet.getString("player_rank");
                    rank.set(Rank.valueOf(rankStr));
                }
            }
        }, playerId.toString());
        return rank.get();
    }

    public Map<UUID, Rank> getAllRanks() {
        final Map<UUID, Rank> ranks = new ConcurrentHashMap<>();
        provider.executeSelectQuery(SELECT_ALL_RANKS_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null) {
                    while (resultSet.next()) {
                        UUID playerId = UUID.fromString(resultSet.getString("player_id"));
                        String rankStr = resultSet.getString("player_rank");
                        try {
                            Rank rank = Rank.valueOf(rankStr);
                            ranks.put(playerId, rank);
                        } catch (IllegalArgumentException ex) {
                            // An unknown rank name is ignored, so that player falls back to the default rank.
                            // Logged once per bad value, so a corrupt table cannot flood the console.
                            if (UNKNOWN_RANKS.add(rankStr)) {
                                Logger.getLogger(RanksDAO.class.getName()).log(Level.WARNING,
                                        "Unknown rank '" + rankStr + "' in the ranks table is ignored", ex);
                            }
                        }
                    }
                }
            }
        });
        return ranks;
    }

    public void deleteRank(UUID playerId) {
        provider.executeUpdateQuery(DELETE_RANK_BY_PLAYER_ID_QUERY, playerId.toString());
    }

    public void deleteRanksByFaction(UUID factionId) {
        provider.executeUpdateQuery(DELETE_RANKS_BY_FACTION_QUERY, factionId.toString());
    }
}
