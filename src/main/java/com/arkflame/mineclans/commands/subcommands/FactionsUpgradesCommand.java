package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.MenuConfig;
import com.arkflame.mineclans.menus.UpgradesMenu;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.UpgradesService;

public final class FactionsUpgradesCommand {
    public static void onCommand(Player player) {
        MineClans plugin = MineClans.getInstance();
        UpgradesService service = plugin.getUpgradesService();
        if (!player.hasPermission(UpgradesService.PERMISSION)) {
            player.sendMessage(MineClans.getInstance().getMessages(player).getText("features.upgrades.no-permission"));
        } else if (!service.isEnabled() || !MenuConfig.globallyEnabled(plugin)
                || !MenuConfig.load(plugin, "upgrades").enabled(true)) {
            player.sendMessage(plugin.getMessages(player).getText("features.disabled"));
        } else {
            FactionPlayer profile = plugin.getAPI().getFactionPlayer(player);
            Faction faction = profile == null ? null : profile.getFaction();
            if (faction == null) {
                player.sendMessage(MineClans.getInstance().getMessages(player).getText("features.upgrades.no-clan"));
                return;
            }
            new UpgradesMenu(service, faction, player).openInventory(player);
        }
    }
}
