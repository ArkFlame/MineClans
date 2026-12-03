package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.RankChangeResult;
import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.services.RankAssignmentRules;
import com.arkflame.mineclans.services.RolesService;

public class FactionsPromoteCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String playerName = args.getText(1);
        String rankText = args.getText(2);
        Rank requested = null;
        if (rankText != null) {
            requested = RolesService.parseRole(rankText);
            if (requested == null) {
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player)
                        .getText("factions.promote.invalid_rank")
                        .replace("%ranks%", RankAssignmentRules.namesText(RankAssignmentRules.assignable(Rank.LEADER))));
                return;
            }
        }
        final Rank explicit = requested;
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().promote(player, playerName, explicit), promoteResult -> {
        RankChangeResultType resultType = promoteResult.getResultType();
        String basePath = "factions.promote.";

        switch (resultType) {
            case SUPERIOR_RANK:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "superior_rank"));
                break;
            case PLAYER_NOT_FOUND:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "player_not_found"));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case CANNOT_PROMOTE:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "cannot_promote"));
                break;
            case CANNOT_PROMOTE_TO_LEADER:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "cannot_promote_to_leader"));
                break;
            case SUCCESS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                break;
            default:
                break;
        }
        });
    }
}
