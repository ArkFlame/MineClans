package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.api.results.ToggleChatResult.ToggleChatState;

public class FactionsChatCommand {
    public static void onCommand(Player player) {
        MineClans mineClans = MineClans.getInstance();
        String basePath = "factions.chat.";

        ToggleChatResult result = mineClans.getAPI().toggleChat(player);
        ToggleChatState state = result.getState();

        switch (state) {
            case FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "faction"));
                break;
            case ALLIANCE:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "alliance"));
                break;
            case DISABLED:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "disabled"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "not_in_faction"));
                break;
            default:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "unknown_error"));
                break;
        }
    }
}
