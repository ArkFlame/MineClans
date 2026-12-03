package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.menus.MembersMenu;
import com.arkflame.mineclans.menus.MenuConfig;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

public class FactionsMembersCommand {
    private static final String BASE_PATH = "factions.members.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans plugin = MineClans.getInstance();
        MineClansAPI api = plugin.getAPI();
        ConfigWrapper messages = plugin.getMessages(player);

        if (!MenuConfig.globallyEnabled(plugin) || !MenuConfig.load(plugin, "members").enabled(true)) {
            ChatColors.sendMessage(player, messages.getText("features.disabled"));
            return;
        }

        String requested = args.getText(1);
        Faction faction = requested == null ? api.getFaction(player) : api.getFaction(requested);
        if (requested != null && faction == null) {
            ChatColors.sendMessage(player, messages.getText(BASE_PATH + "invalid_faction"));
            return;
        }
        if (faction == null) {
            ChatColors.sendMessage(player, messages.getText(BASE_PATH + "not_in_faction"));
            return;
        }
        new MembersMenu(player, faction).openInventory(player);
    }
}
