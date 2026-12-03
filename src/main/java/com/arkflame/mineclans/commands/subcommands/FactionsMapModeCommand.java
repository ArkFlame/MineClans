package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

/**
 * Toggles chunk border particles (the old /f map behaviour).
 */
public class FactionsMapModeCommand {
    public static void onCommand(Player player, ModernArguments args) {
        MineClans.runDatabaseThenForEntity(player,
                () -> MineClans.getInstance().getFactionPlayerManager().getOrLoad(player.getUniqueId()),
                factionPlayer -> {
                    if (factionPlayer == null) {
                        return;
                    }
                    boolean isMapViewer = !factionPlayer.isMapViewer();
                    factionPlayer.setMapViewer(isMapViewer);
                    if (isMapViewer) {
                        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.map.enabled"));
                    } else {
                        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.map.disabled"));
                    }
                });
    }
}
