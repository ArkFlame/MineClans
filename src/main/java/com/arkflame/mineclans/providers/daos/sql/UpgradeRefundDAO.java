package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.services.UpgradeRefund;

/**
 * Persists refunds owed for upgrades whose save failed, until the player is paid out.
 */
public class UpgradeRefundDAO {
    private final DatabaseProvider provider;
    private final String table;

    public UpgradeRefundDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.table = MineClans.getSqlTableNames().getUpgradeRefunds();
    }

    public void createTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + table
                + " (refund_id CHAR(36) NOT NULL, player_id CHAR(36) NOT NULL, faction_id CHAR(36) NOT NULL,"
                + " funds VARCHAR(16) NOT NULL, money DOUBLE NOT NULL, items TEXT NOT NULL,"
                + " created_at BIGINT NOT NULL, PRIMARY KEY (player_id, refund_id))");
    }

    public void insert(UpgradeRefund refund) {
        provider.executeUpdateQuery("INSERT INTO " + table
                + " (refund_id, player_id, faction_id, funds, money, items, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                refund.id, refund.playerId.toString(), refund.factionId.toString(), refund.funds.name(),
                refund.money, refund.items, System.currentTimeMillis());
    }

    public List<UpgradeRefund> pendingFor(UUID playerId) {
        List<UpgradeRefund> refunds = new ArrayList<>();
        provider.executeSelectQuery("SELECT refund_id, faction_id, funds, money, items FROM " + table
                + " WHERE player_id = ? ORDER BY created_at",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            refunds.add(new UpgradeRefund(rows.getString(1), playerId,
                                    UUID.fromString(rows.getString(2)),
                                    UpgradeRefund.Funds.valueOf(rows.getString(3)),
                                    rows.getDouble(4), rows.getString(5)));
                        }
                    }
                }, playerId.toString());
        return refunds;
    }

    /**
     * Drops the clan-bank refunds of a disbanded clan: their target balance no longer exists. Wallet refunds
     * belong to the player and stay until they are paid out on join. Returns the number of rows removed.
     */
    public int deleteClanBankByFaction(UUID factionId) {
        return provider.executeUpdateQuery("DELETE FROM " + table + " WHERE faction_id = ? AND funds = ?",
                factionId.toString(), UpgradeRefund.Funds.CLAN_BANK.name());
    }

    public void delete(UUID playerId, String refundId) {
        provider.executeUpdateQuery("DELETE FROM " + table + " WHERE player_id = ? AND refund_id = ?",
                playerId.toString(), refundId);
    }
}
