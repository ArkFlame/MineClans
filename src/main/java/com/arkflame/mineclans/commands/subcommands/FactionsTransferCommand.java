package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.TransferResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsTransferCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String newOwnerName = args.getText(1);
        String basePath = "factions.transfer.";

        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().transfer(player, newOwnerName), transferResult -> {
        switch (transferResult.getState()) {
            case MEMBER_NOT_FOUND:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "member_not_found"));
                break;
            case NOT_OWNER:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_owner"));
                break;
            case SAME_OWNER:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "same_owner"));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_faction"));
                break;
            case NULL_NAME:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "null_name"));
                break;
            case SUCCESS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success")
                                       .replace("%new_owner%", newOwnerName));
                break;
            default:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "unknown_error"));
                break;
        }
        });
    }
}
