package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.OpenResult;
import com.arkflame.mineclans.api.results.OpenResult.OpenResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public class FactionsOpenCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        OpenResult openResult = MineClans.getInstance().getAPI().toggleOpen(player);
        OpenResultState state = openResult.getState();
        String basePath = "factions.open.";

        switch (state) {
            case NO_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "no_faction"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, messages.getText(basePath + "no_permission"));
                break;
            case SUCCESS:
                boolean open = openResult.isOpen();
                Faction faction = openResult.getFaction();

                if (open) {
                    faction.sendLocalizedMessage(basePath + "faction_opened", "%player%", player.getName());
                } else {
                    faction.sendLocalizedMessage(basePath + "faction_closed", "%player%", player.getName());
                }
                break;
            default:
                break;
        }
    }
}
