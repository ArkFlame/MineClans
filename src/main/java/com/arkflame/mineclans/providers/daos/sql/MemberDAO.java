package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class MemberDAO {
    protected final String CREATE_MEMBERS_TABLE_QUERY;

    protected final String ADD_MEMBER_QUERY;
    protected final String REMOVE_MEMBER_QUERY;
    protected final String REMOVE_MEMBERS_BY_FACTION_QUERY;
    protected final String SELECT_MEMBERS_BY_FACTION_QUERY;
    protected final String GET_FACTION_BY_MEMBER_QUERY;
    protected final String CHECK_MEMBERSHIP_QUERY;
    protected final String COUNT_MEMBERS_QUERY;
    protected final String SELECT_ALL_MEMBERS_QUERY;

    private final DatabaseProvider provider;
    private final String table;

    public MemberDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getMembers();

        this.CREATE_MEMBERS_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + table + " (" +
                "faction_id CHAR(36) NOT NULL," +
                "member_id CHAR(36) NOT NULL," +
                "PRIMARY KEY (faction_id, member_id))";
        this.ADD_MEMBER_QUERY = "INSERT INTO " + table + " (faction_id, member_id) VALUES (?, ?) "
                + provider.getDialect().upsertClause("faction_id, member_id", "member_id");
        this.REMOVE_MEMBER_QUERY = "DELETE FROM " + table + " WHERE faction_id = ? AND member_id = ?";
        this.REMOVE_MEMBERS_BY_FACTION_QUERY = "DELETE FROM " + table + " WHERE faction_id = ?";
        this.SELECT_MEMBERS_BY_FACTION_QUERY = "SELECT member_id FROM " + table + " WHERE faction_id = ?";
        this.GET_FACTION_BY_MEMBER_QUERY = "SELECT faction_id FROM " + table + " WHERE member_id = ?";
        this.CHECK_MEMBERSHIP_QUERY = "SELECT member_id FROM " + table + " WHERE faction_id = ? AND member_id = ?";
        this.COUNT_MEMBERS_QUERY = "SELECT COUNT(*) FROM " + table + " WHERE faction_id = ?";
        this.SELECT_ALL_MEMBERS_QUERY = "SELECT faction_id, member_id FROM " + table;
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_MEMBERS_TABLE_QUERY);
    }

    public void addMember(UUID factionId, UUID memberId) {
        provider.executeUpdateQuery(ADD_MEMBER_QUERY, factionId.toString(), memberId.toString());
    }

    public boolean addMemberBelowCap(UUID factionId, UUID memberId, int cap) {
        return provider.withTransaction(connection -> {
            if (provider.getFactionDAO().lockOwner(connection, factionId) == null) return false;
            boolean alreadyMember = provider.executeQuery(connection, "check faction membership",
                    CHECK_MEMBERSHIP_QUERY, ResultSet::next, factionId, memberId);
            if (alreadyMember) return false;
            int count = provider.executeQuery(connection, "count faction members",
                    COUNT_MEMBERS_QUERY, rows -> {
                        rows.next();
                        return rows.getInt(1);
                    }, factionId);
            if (count >= cap) return false;
            provider.executeUpdate(connection, "add faction member", ADD_MEMBER_QUERY, factionId, memberId);
            return true;
        });
    }

    public void removeMember(UUID factionId, UUID memberId) {
        provider.executeUpdateQuery(
                REMOVE_MEMBER_QUERY,
                factionId.toString(),
                memberId.toString());
    }

    public void removeMembers(UUID factionId) {
        provider.executeUpdateQuery(REMOVE_MEMBERS_BY_FACTION_QUERY, factionId.toString());
    }

    /** Every clan's members in one query, keyed by faction id. Used by the inactivity sweep. */
    public java.util.Map<UUID, Collection<UUID>> membersByFaction() {
        final java.util.Map<UUID, Collection<UUID>> byFaction = new java.util.HashMap<>();
        provider.executeSelectQuery(SELECT_ALL_MEMBERS_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet resultSet) throws SQLException {
                while (resultSet.next()) {
                    UUID factionId = UUID.fromString(resultSet.getString(1));
                    byFaction.computeIfAbsent(factionId, id -> new java.util.ArrayList<>())
                            .add(UUID.fromString(resultSet.getString(2)));
                }
            }
        });
        return byFaction;
    }

    public Collection<UUID> getMembers(UUID factionId) {
        final Collection<UUID> members = ConcurrentHashMap.newKeySet();
        provider.executeSelectQuery(SELECT_MEMBERS_BY_FACTION_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet != null) {
                    while (resultSet.next()) {
                        UUID memberId = UUID.fromString(resultSet.getString("member_id"));
                        members.add(memberId);
                    }
                }
            }
        }, factionId.toString());
        return members;
    }
}
