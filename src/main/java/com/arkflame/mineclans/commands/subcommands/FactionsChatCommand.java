package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.api.results.ToggleChatResult.ToggleChatState;
import com.arkflame.mineclans.chat.ChatChannel;

public class FactionsChatCommand {
    private static final String BASE_PATH = "factions.chat.";

    /** {@code /f chat} with no argument toggles the channel, as before. */
    public static void onCommand(Player player) {
        onCommand(player, "");
    }

    /**
     * {@code /f chat [f|a|t|public]}. A channel name sets the mode directly;
     * no argument cycles it. The mode persists for the session.
     */
    public static void onCommand(Player player, String channel) {
        MineClans mineClans = MineClans.getInstance();
        ToggleChatResult result;
        if (channel == null || channel.trim().isEmpty()) {
            result = mineClans.getAPI().toggleChat(player);
        } else {
            ChatChannel target = ChatChannel.parse(channel);
            if (target == null) {
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "invalid_channel"));
                return;
            }
            result = mineClans.getAPI().setChatMode(player, target.toState());
        }

        ToggleChatState state = result.getState();
        switch (state) {
            case FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "faction"));
                break;
            case ALLIANCE:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "alliance"));
                break;
            case TRUCE:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "truce"));
                break;
            case DISABLED:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "disabled"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "not_in_faction"));
                break;
            default:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(BASE_PATH + "unknown_error"));
                break;
        }
    }
}
