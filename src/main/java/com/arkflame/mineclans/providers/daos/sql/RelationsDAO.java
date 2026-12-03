package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.models.RelationRequest;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class RelationsDAO {
    protected final String CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS mineclans_relations (" +
            "faction_id CHAR(36) NOT NULL," +
            "target_faction_id CHAR(36) NOT NULL," +
            "relation_type VARCHAR(64) NOT NULL," +
            "PRIMARY KEY (faction_id, target_faction_id))";

    protected final String INSERT_RELATION_QUERY = "INSERT INTO mineclans_relations (faction_id, target_faction_id, relation_type) VALUES (?, ?, ?)";

    protected final String INSERT_OR_UPDATE_RELATION_QUERY;

    protected final String DELETE_RELATION_BY_ID_QUERY = "DELETE FROM mineclans_relations WHERE faction_id = ? AND target_faction_id = ?";

    protected final String SELECT_RELATIONS_BY_FACTION_ID_QUERY = "SELECT target_faction_id, relation_type FROM mineclans_relations WHERE faction_id = ?";

    protected final String DELETE_RELATIONS_BY_FACTION_ID_QUERY = "DELETE FROM mineclans_relations WHERE faction_id = ?";

    protected final String DELETE_RELATIONS_BY_TARGET_ID_QUERY = "DELETE FROM mineclans_relations WHERE target_faction_id = ?";

    protected final String CREATE_REQUEST_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS mineclans_relation_requests ("
            + "requester_id CHAR(36) NOT NULL,"
            + "target_id CHAR(36) NOT NULL,"
            + "relation_type VARCHAR(64) NOT NULL,"
            + "created_at BIGINT NOT NULL,"
            + "PRIMARY KEY (requester_id, target_id))";

    protected final String INSERT_OR_UPDATE_REQUEST_QUERY;

    protected final String SELECT_REQUESTS_BY_TARGET_QUERY = "SELECT requester_id, relation_type, created_at FROM mineclans_relation_requests WHERE target_id = ?";

    protected final String SELECT_REQUEST_QUERY = "SELECT relation_type, created_at FROM mineclans_relation_requests WHERE requester_id = ? AND target_id = ?";

    protected final String DELETE_REQUEST_QUERY = "DELETE FROM mineclans_relation_requests WHERE requester_id = ? AND target_id = ?";

    protected final String DELETE_REQUESTS_BY_FACTION_QUERY = "DELETE FROM mineclans_relation_requests WHERE requester_id = ? OR target_id = ?";

    private final DatabaseProvider provider;

    public RelationsDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.INSERT_OR_UPDATE_RELATION_QUERY = "INSERT INTO mineclans_relations (faction_id, target_faction_id, relation_type) " +
                "VALUES (?, ?, ?) " +
                provider.getDialect().upsertClause("faction_id, target_faction_id", "relation_type");
        this.INSERT_OR_UPDATE_REQUEST_QUERY = "INSERT INTO mineclans_relation_requests (requester_id, target_id, relation_type, created_at) " +
                "VALUES (?, ?, ?, ?) " +
                provider.getDialect().upsertClause("requester_id, target_id", "relation_type", "created_at");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLE_QUERY);
        provider.executeUpdateQuery(CREATE_REQUEST_TABLE_QUERY);
    }

    public void createRequest(UUID requesterId, UUID targetId, String relationType, long createdAt) {
        provider.executeUpdateQuery(INSERT_OR_UPDATE_REQUEST_QUERY, requesterId, targetId, relationType, createdAt);
    }

    public java.util.Collection<RelationRequest> getRequestsByTargetId(UUID targetId) {
        final Collection<RelationRequest> requests = ConcurrentHashMap.newKeySet();
        provider.executeSelectQuery(SELECT_REQUESTS_BY_TARGET_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null) {
                    while (resultSet.next()) {
                        requests.add(new RelationRequest(
                                UUID.fromString(resultSet.getString("requester_id")),
                                targetId,
                                resultSet.getString("relation_type"),
                                resultSet.getLong("created_at")));
                    }
                }
            }
        }, targetId);
        return requests;
    }

    public RelationRequest getRequest(UUID requesterId, UUID targetId) {
        final RelationRequest[] request = { null };
        provider.executeSelectQuery(SELECT_REQUEST_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null && resultSet.next()) {
                    request[0] = new RelationRequest(requesterId, targetId,
                            resultSet.getString("relation_type"), resultSet.getLong("created_at"));
                }
            }
        }, requesterId, targetId);
        return request[0];
    }

    public void deleteRequest(UUID requesterId, UUID targetId) {
        provider.executeUpdateQuery(DELETE_REQUEST_QUERY, requesterId, targetId);
    }

    public void deleteRequestsByFaction(UUID factionId) {
        provider.executeUpdateQuery(DELETE_REQUESTS_BY_FACTION_QUERY, factionId, factionId);
    }

    public void insertRelation(UUID factionId, UUID targetFactionId, String relationType) {
        provider.executeUpdateQuery(INSERT_RELATION_QUERY,
                factionId, targetFactionId, relationType);
    }

    public void insertOrUpdateRelation(UUID factionId, UUID targetFactionId, String relationType) {
        provider.executeUpdateQuery(INSERT_OR_UPDATE_RELATION_QUERY, factionId, targetFactionId, relationType);
    }

    public void removeRelationById(UUID factionId, UUID targetFactionId) {
        provider.executeUpdateQuery(DELETE_RELATION_BY_ID_QUERY,
                factionId, targetFactionId);
    }

    public Collection<Relation> getRelationsByFactionId(UUID factionId) {
        final Collection<Relation> relations = ConcurrentHashMap.newKeySet();
        provider.executeSelectQuery(SELECT_RELATIONS_BY_FACTION_ID_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null) {
                    while (resultSet.next()) {
                        UUID targetFactionId = UUID.fromString(resultSet.getString("target_faction_id"));
                        String relationType = resultSet.getString("relation_type");
                        Relation relation = new Relation(factionId, targetFactionId, relationType);
                        relations.add(relation);
                    }
                }
            };
        }, factionId);
        return relations;
    }

    public void removeRelationsById(UUID id) {
        provider.executeUpdateQuery(DELETE_RELATIONS_BY_FACTION_ID_QUERY, id);
        provider.executeUpdateQuery(DELETE_RELATIONS_BY_TARGET_ID_QUERY, id);
        deleteRequestsByFaction(id);
    }

    public void removeRelationsByTargetId(UUID targetId) {
        provider.executeUpdateQuery(DELETE_RELATIONS_BY_TARGET_ID_QUERY, targetId);
    }
}
