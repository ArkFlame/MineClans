package com.arkflame.mineclans.providers;

import java.util.UUID;

/**
 * Deletes every stored row keyed by a clan id. Every disband path calls this one method, so a table added to
 * the clan is cleaned in one place. Run it inside {@link DatabaseProvider#withTransaction}.
 *
 * <p>Rows that are intentionally kept after a disband:
 * <ul>
 * <li>{@code war_history}: the finished-war record, a historical ledger.</li>
 * <li>Audit log entries (written by {@code AuditLogFeature}, outside these tables).</li>
 * <li>{@code playtime} and {@code marker_preferences}: keyed by player, not by clan.</li>
 * <li>{@code upgrade_refunds} rows with {@code funds = WALLET}: owed to the player, paid on join.</li>
 * </ul>
 */
public final class ClanDataPurge {
    private ClanDataPurge() {
    }

    public static void purge(DatabaseProvider provider, UUID clanId) {
        // Ranks are found through the members table, so they go before the members rows.
        provider.getRanksDAO().deleteRanksByFaction(clanId);
        provider.getClaimedChunksDAO().unclaimAllChunks(clanId);
        // Trust grants the clan made over its own claims; the in-memory list is dropped by ClaimTrustFeature.
        provider.getClaimTrustDAO().deleteByClan(clanId);
        provider.getClanAchievementDAO().deleteByClan(clanId);
        com.arkflame.mineclans.MineClans plugin = com.arkflame.mineclans.MineClans.getInstance();
        if (plugin != null && plugin.getClaimTrust() != null) {
            plugin.getClaimTrust().forgetClan(clanId);
        }
        provider.getChestDAO().deleteChest(clanId);
        provider.getScoreDAO().deleteScore(clanId);
        provider.getInvitedDAO().removeInvitedMembers(clanId);
        // Also clears relation requests in both directions.
        provider.getRelationsDAO().removeRelationsById(clanId);
        provider.getFactionJoinHistoryDAO().deleteByFaction(clanId);
        provider.getMemberDAO().removeMembers(clanId);
        provider.getFactionPlayerDAO().clearFactionId(clanId);
        provider.getWarDAO().removeFaction(clanId);
        provider.getWarKillDAO().removeFaction(clanId);
        provider.getBankLogDAO().deleteByFaction(clanId);
        provider.getUpgradeRefundDAO().deleteClanBankByFaction(clanId);
        // The faction row and its features (tags, warps, roles, claim flags, homes).
        provider.getFactionDAO().removeFaction(clanId);
        provider.getUpgradeDAO().delete(clanId);
        provider.getQuestDAO().delete(clanId);
        provider.getClanTaskDAO().delete(clanId);
        provider.getPerkDAO().delete(clanId);
        provider.getClanProgressDAO().delete(clanId);
    }
}
