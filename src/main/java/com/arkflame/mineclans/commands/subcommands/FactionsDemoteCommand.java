package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.RankChangeResult;
import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsDemoteCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String playerName = args.getText(1);
        MineClans mineClans = MineClans.getInstance();
        String basePath = "factions.demote.";

        MineClans.runDatabaseThenForEntity(player, () -> mineClans.getAPI().demote(player, playerName), demoteResult -> {
        RankChangeResultType resultType = demoteResult.getResultType();

        switch (resultType) {
            case SUPERIOR_RANK:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "superior_rank"));
                break;
            case PLAYER_NOT_FOUND:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "player_not_found"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_permission"));
                break;
            case CANNOT_DEMOTE:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "cannot_demote"));
                break;
            case SUCCESS:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "success"));
                break;
            default:
                break;
        }
        });
    }
}
