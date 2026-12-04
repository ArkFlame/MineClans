package com.arkflame.mineclans.services;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Single entry point used by the existing static subcommands to honour the
 * configurable per-role permissions without duplicating rank checks.
 */
public final class RoleGate {
    private RoleGate() {
    }

    /** Whether a rank of a clan has the permission, under the same roles switch as {@link #allowed}. */
    public static boolean allowedForRank(com.arkflame.mineclans.models.Faction faction,
            com.arkflame.mineclans.enums.Rank rank, String permission) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getRolesService() == null
                || !plugin.getConfigService().isEnabled("roles")) {
            return true;
        }
        return plugin.getRolesService().allows(faction, rank, permission);
    }

    public static boolean allowed(Player player, String permission) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getRolesService() == null
                || !plugin.getConfigService().isEnabled("roles")) {
            return true;
        }
        FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        if (member == null || member.getFaction() == null) {
            return true;
        }
        return plugin.getRolesService().allows(member.getFaction(), member.getRank(), permission);
    }
}
