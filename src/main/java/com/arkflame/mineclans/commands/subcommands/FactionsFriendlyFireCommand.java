package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.FriendlyFireResult;
import com.arkflame.mineclans.api.results.FriendlyFireResult.FriendlyFireResultState;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsFriendlyFireCommand {
    public static void onCommand(Player player, ModernArguments args) {
        FriendlyFireResult result = MineClans.getInstance().getAPI().toggleFriendlyFire(player);
        FriendlyFireResultState state = result.getState();
        String basePath = "factions.friendly_fire.";

        switch (state) {
            case ENABLED:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "enabled"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case DISABLED:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "disabled"));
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
