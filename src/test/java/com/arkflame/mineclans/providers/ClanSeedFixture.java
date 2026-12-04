package com.arkflame.mineclans.providers;

import java.util.UUID;

import com.arkflame.mineclans.MineClans;

/**
 * Shared seed for the clan-keyed tests: one clan with rows in every table that {@link ClanDataPurge} touches, written
 * to a real SQLite database. Used by {@link ClanDataPurgeTest} and by the end-to-end delete test in the services
 * package.
 */
public final class ClanSeedFixture {
    private ClanSeedFixture() {
    }

    public static void seedEveryClanTable(DatabaseProvider provider, UUID clan, UUID rival, UUID member,
            UUID otherMember, UUID invitee) {
        MineClans.SqlTableNames t = MineClans.getSqlTableNames();
        String features = t.getFactions() + "_features";
        String upgrades = t.getFactions() + "_upgrades";
        String chestPages = t.getChests() + "_pages";
        UUID bankEntry = UUID.randomUUID();
        UUID clanBankRefund = UUID.randomUUID();
        UUID walletRefund = UUID.randomUUID();
        UUID warId = UUID.randomUUID();

        update(provider, "INSERT INTO " + t.getFactions() + " (faction_id, owner_id, display_name, name) VALUES (?, ?, ?, ?)",
                clan.toString(), member.toString(), "Clan", "clan");
        update(provider, "INSERT INTO " + t.getFactions() + " (faction_id, owner_id, display_name, name) VALUES (?, ?, ?, ?)",
                rival.toString(), otherMember.toString(), "Rival", "rival");
        update(provider, "INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "tag", "value", "CLN");
        update(provider, "INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "warp", "main", "1,2,3");
        update(provider, "INSERT INTO " + features + " (faction_id, feature, setting_key, setting_value) VALUES (?, ?, ?, ?)",
                clan.toString(), "roles", "lieutenant", "ADMIN");
        update(provider, "INSERT INTO " + upgrades + " (faction_id, upgrade_key, upgrade_level) VALUES (?, ?, ?)",
                clan.toString(), "bank", 1);
        update(provider, "INSERT INTO " + t.getChests() + " (faction_id, chest_contents) VALUES (?, ?)", clan.toString(), "x");
        update(provider, "INSERT INTO " + chestPages + " (faction_id, page_number, chest_contents) VALUES (?, ?, ?)",
                clan.toString(), 1, "x");
        update(provider, "INSERT INTO " + t.getChests() + "_parked (faction_id, page_number, chest_contents)"
                + " VALUES (?, ?, ?)", clan.toString(), 2, "held");
        update(provider, "INSERT INTO " + t.getMembers() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                member.toString());
        update(provider, "INSERT INTO " + t.getMembers() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                otherMember.toString());
        update(provider, "INSERT INTO " + t.getInvited() + " (faction_id, member_id) VALUES (?, ?)", clan.toString(),
                invitee.toString());
        update(provider, "INSERT INTO " + t.getRanks() + " (player_id, player_rank) VALUES (?, ?)", member.toString(),
                "LEADER");
        update(provider, "INSERT INTO " + t.getPlayers() + " (player_id, faction_id, name) VALUES (?, ?, ?)",
                member.toString(), clan.toString(), "Alpha");
        update(provider, "INSERT INTO " + t.getRelations() + " (faction_id, target_faction_id, relation_type) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), "ENEMY");
        update(provider, "INSERT INTO " + t.getRelations() + " (faction_id, target_faction_id, relation_type) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), "ALLY");
        update(provider, "INSERT INTO " + t.getRelationRequests()
                + " (requester_id, target_id, relation_type, created_at) VALUES (?, ?, ?, ?)",
                clan.toString(), rival.toString(), "ALLY", 1L);
        update(provider, "INSERT INTO " + t.getRelationRequests()
                + " (requester_id, target_id, relation_type, created_at) VALUES (?, ?, ?, ?)",
                rival.toString(), clan.toString(), "TRUCE", 1L);
        update(provider, "INSERT INTO " + t.getScore() + " (faction_id, score) VALUES (?, ?)", clan.toString(), 10.0);
        update(provider, "INSERT INTO " + t.getChunks() + " (faction_id, chunk_x, chunk_z, server_name, world_name)"
                + " VALUES (?, ?, ?, ?, ?)", clan.toString(), 1, 2, "srv", "world");
        update(provider, "INSERT INTO " + t.getPlayerJoins() + " (event_id, faction_id, player_id, player_name, server_name,"
                + " joined_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)", UUID.randomUUID().toString(),
                clan.toString(), member.toString(), "Alpha", "srv");
        update(provider, "INSERT INTO " + t.getQuestProgress() + " (faction_id, quest_id, period_key, progress, completed,"
                + " claimed) VALUES (?, ?, ?, ?, ?, ?)", clan.toString(), "quest", "2026-12-03", 1, false, false);
        update(provider, "INSERT INTO " + t.getPerks() + " (faction_id, perk_key, expires_at) VALUES (?, ?, ?)",
                clan.toString(), "perk", 9999999999999L);
        update(provider, "INSERT INTO " + t.getProgress() + " (faction_id, experience, clan_level, upgrade_points)"
                + " VALUES (?, ?, ?, ?)", clan.toString(), 5L, 1, 2);
        update(provider, "INSERT INTO " + t.getBankLog() + " (faction_id, entry_id, player_id, player_name, action, amount,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", clan.toString(), bankEntry.toString(),
                member.toString(), "Alpha", "DEPOSIT", 5.0, 1L);
        update(provider, "INSERT INTO " + t.getUpgradeRefunds() + " (refund_id, player_id, faction_id, funds, money, items,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", clanBankRefund.toString(), member.toString(),
                clan.toString(), "CLAN_BANK", 3.0, "", 1L);
        update(provider, "INSERT INTO " + t.getUpgradeRefunds() + " (refund_id, player_id, faction_id, funds, money, items,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", walletRefund.toString(), otherMember.toString(),
                clan.toString(), "WALLET", 4.0, "", 1L);
        update(provider, "INSERT INTO " + t.getWars() + " (faction_id, enemy_id, started_at) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), 1L);
        update(provider, "INSERT INTO " + t.getWars() + " (faction_id, enemy_id, started_at) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), 1L);
        update(provider, "INSERT INTO " + t.getWarKills() + " (faction_id, enemy_id, kills) VALUES (?, ?, ?)",
                clan.toString(), rival.toString(), 2L);
        update(provider, "INSERT INTO " + t.getWarKills() + " (faction_id, enemy_id, kills) VALUES (?, ?, ?)",
                rival.toString(), clan.toString(), 3L);
        update(provider, "INSERT INTO " + t.getWarHistory() + " (war_id, attacker_id, attacker_name, defender_id,"
                + " defender_name, winner_id, winner_name, reason, attacker_kills, defender_kills, reward,"
                + " started_at, ended_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", warId.toString(),
                clan.toString(), "clan", rival.toString(), "rival", clan.toString(), "clan", "DONE", 1L, 0L,
                0.0, 1L, 2L);
        update(provider, "INSERT INTO " + t.getClaimTrust() + " (clan_id, player_id) VALUES (?, ?)", clan.toString(),
                invitee.toString());
        update(provider, "INSERT INTO " + t.getPlaytime() + " (player_id, seconds) VALUES (?, ?)", member.toString(), 100L);
        update(provider, "INSERT INTO " + t.getClanAchievements() + " (clan_id, tier_key, granted_at) VALUES (?, ?, ?)",
                clan.toString(), "members-10", 1L);
        update(provider, "INSERT INTO " + t.getClanTaskStats() + " (clan_id, tasks_completed, quests_completed,"
                + " events_completed, events_won, updated_at) VALUES (?, 1, 1, 0, 0, 1)", clan.toString());
        update(provider, "INSERT INTO " + t.getClanTaskLog() + " (clan_id, task_type, task_key, period_key, at)"
                + " VALUES (?, 'quest', 'seed-quest', 'seed-period', 1)", clan.toString());
        update(provider, "INSERT INTO " + t.getMarkerPreferences() + " (player_id, marker_key, enabled) VALUES (?, ?, ?)",
                member.toString(), "claims", true);
    }

    private static void update(DatabaseProvider provider, String sql, Object... params) {
        provider.executeUpdateQuery(sql, params);
    }
}
