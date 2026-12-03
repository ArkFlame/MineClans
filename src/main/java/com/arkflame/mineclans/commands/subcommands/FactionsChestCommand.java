package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.OpenChestResult;

public class FactionsChestCommand {
    public static void onCommand(Player player) {
        MineClans mineClans = MineClans.getInstance();
        String basePath = "factions.chest.";

        if (!com.arkflame.mineclans.services.RoleGate.allowed(player, "chest")) {
            ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_permission"));
            return;
        }

        MineClans.runForEntity(player, () -> {
            OpenChestResult result = mineClans.getAPI().openChest(player);

            switch (result.getResultType()) {
                case SUCCESS:
                    ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "success"));
                    break;
                case NOT_IN_FACTION:
                    ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "not_in_faction"));
                    break;
                case NO_PERMISSION:
                    ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_permission"));
                    break;
                case ERROR:
                    ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "error"));
                    break;
                default:
                    ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "unknown_result"));
                    break;
            }
        });
    }
}
