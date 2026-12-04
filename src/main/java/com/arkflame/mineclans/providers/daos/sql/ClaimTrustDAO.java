package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.SqlIndexes;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Per-player claim trust: one row per (clan, player) pair that a clan moderator granted with {@code /f trust}. Created
 * by the 2026_12_03_claim_trust_v1 migration. Rows go when the clan disbands (ClanDataPurge), when the trusted player
 * joins a clan (ClanMemberOps), or when a moderator untrusts them. Callers run these methods on the database executor.
 */
public class ClaimTrustDAO {
    private final DatabaseProvider provider;
    private final String table;

    public ClaimTrustDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getClaimTrust();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (clan_id CHAR(36) NOT NULL, player_id CHAR(36) NOT NULL, PRIMARY KEY (clan_id, player_id))");
        // Joins clear rows by player, so the player column needs its own index; the primary key covers clan lookups.
        SqlIndexes.ensure(provider, table, "idx_claim_trust_player", "(player_id)");
    }

    /** Adds one trust row. Callers check the limit and existing rows first; the primary key guards duplicates. */
    public void add(UUID clanId, UUID playerId) {
        provider.executeUpdateQuery("INSERT INTO " + table + " (clan_id, player_id) VALUES (?, ?)",
                clanId.toString(), playerId.toString());
    }

    /** Removes one trust row. Returns the number of rows deleted (0 or 1). */
    public int remove(UUID clanId, UUID playerId) {
        return provider.executeUpdateQuery("DELETE FROM " + table + " WHERE clan_id = ? AND player_id = ?",
                clanId.toString(), playerId.toString());
    }

    /** Every player the clan trusts. Bounded by the configured per-clan limit. */
    public Set<UUID> trustedBy(UUID clanId) {
        final Set<UUID> players = new HashSet<>();
        provider.executeSelectQuery("SELECT player_id FROM " + table + " WHERE clan_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            players.add(UUID.fromString(rows.getString(1)));
                        }
                    }
                }, clanId.toString());
        return players;
    }

    /** Clears every trust row a clan granted. Part of the disband purge. */
    public void deleteByClan(UUID clanId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE clan_id = ?", clanId.toString());
    }

    /** Clears every trust row for a player. Used when the player joins a clan, since a member needs no trust. */
    public void deleteByPlayer(UUID playerId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE player_id = ?", playerId.toString());
    }
}
