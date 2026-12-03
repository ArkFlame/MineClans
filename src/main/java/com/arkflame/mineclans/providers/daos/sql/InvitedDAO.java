package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;

import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class InvitedDAO {
    protected final String CREATE_INVITED_TABLE_QUERY;
    protected final String ADD_INVITED_MEMBER_QUERY;
    protected final String REMOVE_INVITED_MEMBER_QUERY = "DELETE FROM mineclans_invited WHERE faction_id = ? AND member_id = ?";
    protected final String IS_MEMBER_INVITED_QUERY = "SELECT 1 FROM mineclans_invited WHERE faction_id = ? AND member_id = ? AND (expires_at = 0 OR expires_at > ?)";
    protected final String GET_INVITED_MEMBERS_QUERY = "SELECT member_id, expires_at FROM mineclans_invited WHERE faction_id = ? AND (expires_at = 0 OR expires_at > ?)";
    protected final String REMOVE_INVITED_MEMBERS_QUERY = "DELETE FROM mineclans_invited WHERE faction_id = ?";
    protected final String GET_INVITING_FACTIONS_QUERY = "SELECT faction_id FROM mineclans_invited WHERE member_id = ? AND (expires_at = 0 OR expires_at > ?)";

    private final DatabaseProvider provider;

    public InvitedDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.CREATE_INVITED_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS mineclans_invited (" +
                "faction_id CHAR(36) NOT NULL," +
                "member_id CHAR(36) NOT NULL," +
                "PRIMARY KEY (faction_id, member_id)" +
                provider.getDialect().inlineIndexes("idx_invited_member_id (member_id)") +
                ")";
        this.ADD_INVITED_MEMBER_QUERY = "INSERT INTO mineclans_invited (faction_id, member_id, expires_at) " +
                "VALUES (?, ?, ?) " +
                provider.getDialect().upsertClause("faction_id, member_id", "expires_at");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_INVITED_TABLE_QUERY);
        provider.executeStatements(provider.getDialect().createIndexStatements("mineclans_invited",
                "idx_invited_member_id (member_id)"));
    }

    public void addInvitedMember(UUID factionId, UUID memberId) {
        addInvitedMember(factionId, memberId, 0);
    }

    public void addInvitedMember(UUID factionId, UUID memberId, long deadline) {
        provider.executeUpdateQuery(
                ADD_INVITED_MEMBER_QUERY,
                factionId, memberId, deadline);
    }

    public void removeInvitedMember(UUID factionId, UUID memberId) {
        provider.executeUpdateQuery(REMOVE_INVITED_MEMBER_QUERY,
                factionId, memberId);
    }

    public boolean isMemberInvited(UUID factionId, UUID memberId) {
        final boolean[] isMemberInvited = { false };
        provider.executeSelectQuery(IS_MEMBER_INVITED_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        isMemberInvited[0] = resultSet.next();
                    }
                }, factionId, memberId, System.currentTimeMillis());
        return isMemberInvited[0];
    }

    public java.util.Collection<UUID> getInvitedMembers(UUID factionId) {
        return getActiveInvites(factionId).keySet();
    }

    public Map<UUID, Long> getActiveInvites(UUID factionId) {
        Map<UUID, Long> invited = new HashMap<>();
        provider.executeSelectQuery(GET_INVITED_MEMBERS_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                while (rows.next()) {
                    invited.put(UUID.fromString(rows.getString("member_id")), rows.getLong("expires_at"));
                }
            }
        }, factionId, System.currentTimeMillis());
        return invited;
    }

    public void removeInvitedMembers(UUID factionId) {
        provider.executeUpdateQuery(REMOVE_INVITED_MEMBERS_QUERY, factionId.toString());
    }

    public java.util.Collection<UUID> getInvitingFactions(UUID memberId) {
        java.util.Collection<UUID> invitingFactions = java.util.concurrent.ConcurrentHashMap.newKeySet();

        provider.executeSelectQuery(GET_INVITING_FACTIONS_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null) {
                    while (resultSet.next()) {
                        invitingFactions.add(UUID.fromString(resultSet.getString("faction_id")));
                    }
                }
            }
        }, memberId, System.currentTimeMillis());

        return invitingFactions;
    }
}
