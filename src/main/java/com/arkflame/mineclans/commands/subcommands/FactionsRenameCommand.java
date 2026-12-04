package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.RenameResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsRenameCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String newName = args.getText(1);
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().rename(player, newName), result -> {
        String basePath = "factions.rename.";

        switch (result.getState()) {
            case COOLDOWN:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "cooldown"));
                break;
            case ALREADY_EXISTS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "already_exists"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case SUCCESS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                break;
            case NULL_NAME:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "null_name"));
                break;
            case ERROR:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                break;
            case INVALID_NAME:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "invalid_name"));
                break;
            case NO_ECONOMY:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_economy"));
                break;
            case INSUFFICIENT_FUNDS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "insufficient_funds"));
                break;
            default:
                break;
        }
        });
    }
}
