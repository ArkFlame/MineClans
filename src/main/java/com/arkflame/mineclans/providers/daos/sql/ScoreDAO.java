package com.arkflame.mineclans.providers.daos.sql;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ScoreDAO {
    protected final String CREATE_TABLE_QUERY;

    protected final String SELECT_SCORE_BY_FACTION_ID_QUERY = "SELECT score FROM mineclans_score WHERE faction_id = ?";

    protected final String INSERT_OR_UPDATE_SCORE_QUERY;

    protected final String SELECT_POSITION_BY_FACTION_ID_QUERY = "SELECT (SELECT COUNT(*) FROM mineclans_score AS mp WHERE mp.score > m.score " +
            "OR (mp.score = m.score AND mp.faction_id < m.faction_id)) AS idx_score " +
            "FROM mineclans_score AS m WHERE m.faction_id = ?";

    protected final String SELECT_FACTION_ID_BY_POSITION_QUERY = "SELECT faction_id FROM (" +
            "SELECT faction_id, RANK() OVER (ORDER BY score DESC, faction_id ASC) as rank " +
            "FROM mineclans_score) ranked WHERE rank = ?";

    protected final String DELETE_SCORE_BY_FACTION_ID_QUERY = "DELETE FROM mineclans_score WHERE faction_id = ?";

    private final DatabaseProvider provider;

    public ScoreDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS mineclans_score (" +
                "faction_id VARCHAR(36) NOT NULL, " +
                "score DOUBLE, " +
                "PRIMARY KEY (faction_id)" +
                provider.getDialect().inlineIndexes("idx_score (score)") +
                ")";
        this.INSERT_OR_UPDATE_SCORE_QUERY = "INSERT INTO mineclans_score (faction_id, score) VALUES (?, ?) " +
                provider.getDialect().upsertClause("faction_id", "score");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLE_QUERY);
        provider.executeStatements(provider.getDialect().createIndexStatements("mineclans_score", "idx_score (score)"));
    }

    public Double getFactionScore(UUID factionId) {
        final Double[] score = { null };
        provider.executeSelectQuery(SELECT_SCORE_BY_FACTION_ID_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet.next()) {
                            score[0] = resultSet.getDouble("score");
                        }
                    }
                }, factionId.toString());
        return score[0];
    }

    public List<String[]> getTop(int limit, int offset) {
        return getTop("score", limit, offset);
    }

    /**
     * @param sort one of score, power, kills or balance. Anything else falls back
     *             to score so the value is safe to interpolate into SQL.
     */
    public List<String[]> getTop(String sort, int limit, int offset) {
        String column;
        switch (sort == null ? "score" : sort.toLowerCase(java.util.Locale.ROOT)) {
            case "power":
                column = "COALESCE((SELECT SUM(p.power) FROM " + MineClans.getSqlTableNames().getPlayers()
                        + " p JOIN " + MineClans.getSqlTableNames().getMembers()
                        + " m ON m.member_id = p.player_id WHERE m.faction_id = f.faction_id), 0)";
                break;
            case "kills":
                column = "COALESCE(f.kills, 0)";
                break;
            case "balance":
                column = "COALESCE(f.balance, 0)";
                break;
            default:
                column = "s.score";
                break;
        }
        List<String[]> entries = new ArrayList<>();
        provider.executeSelectQuery("SELECT f.name, " + column + ", COALESCE(f.kills, 0) FROM mineclans_score s JOIN "
                + FactionDAO.TABLE_NAME + " f ON s.faction_id = f.faction_id"
                + " ORDER BY " + column + " DESC, s.faction_id ASC LIMIT ? OFFSET ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            entries.add(new String[]{rows.getString(1), Double.toString(rows.getDouble(2)),
                                    Integer.toString(rows.getInt(3))});
                        }
                    }
                }, limit, offset);
        return entries;
    }

    public void updateFactionScore(UUID factionId, double score) {
        provider.executeUpdateQuery(INSERT_OR_UPDATE_SCORE_QUERY,
                factionId.toString(), score);
    }

    public int getFactionPosition(UUID factionId) {
        final int[] position = { 0 };
        provider.executeSelectQuery(SELECT_POSITION_BY_FACTION_ID_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet.next()) {
                            position[0] = resultSet.getInt("idx_score");
                        }
                    }
                }, factionId.toString());
        return position[0] + 1;
    }

    public UUID getFactionIdByPosition(int position) {
        final UUID[] factionId = { null };
        provider.executeSelectQuery(SELECT_FACTION_ID_BY_POSITION_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet.next()) {
                            factionId[0] = UUID.fromString(resultSet.getString("faction_id"));
                        }
                    }
                }, position);
        return factionId[0];
    }

    public void removeFaction(UUID factionId) {
        provider.executeUpdateQuery(DELETE_SCORE_BY_FACTION_ID_QUERY,
                factionId.toString());
    }

    public void deleteScore(UUID factionId) {
        removeFaction(factionId);
    }
}
