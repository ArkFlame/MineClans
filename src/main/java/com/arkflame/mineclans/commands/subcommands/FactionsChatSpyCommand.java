package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.managers.ChatSpyManager;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

/** Toggles read-only spying on faction and alliance chat for staff. */
public class FactionsChatSpyCommand {
    public static final String BASE_PATH = "factions.chatspy.";

    public static void onCommand(Player player) {
        ConfigWrapper messages = MineClans.getInstance().getMessages();

        if (!player.hasPermission(ChatSpyManager.PERMISSION)) {
            player.sendMessage(ChatColors.color(messages.getText(BASE_PATH + "no_permission")));
            return;
        }

        boolean spying = ChatSpyManager.getInstance().toggle(player.getUniqueId());
        String key = spying ? "enabled" : "disabled";
        player.sendMessage(ChatColors.color(messages.getText(BASE_PATH + key)));
    }
}
