package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.FactionChatResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsTellLocationCommand {
    public static void onCommand(Player player, ModernArguments args) {
        Location location = player.getLocation();
        String world = location.getWorld().getName();
        int x = (int) location.getX();
        int y = (int) location.getY();
        int z = (int) location.getZ();
        String basePath = "factions.tell_location.";

        String message = MineClans.getInstance().getMessages(player).getText(basePath + "message")
                           .replace("%world%", world)
                           .replace("%x%", String.valueOf(x))
                           .replace("%y%", String.valueOf(y))
                           .replace("%z%", String.valueOf(z));
        FactionChatResult result = MineClans.getInstance().getAPI().sendFactionMessage(player, message);

        switch (result.getState()) {
            case SUCCESS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case ERROR:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                break;
            default:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "unknown_error"));
                break;
        }
    }
}
