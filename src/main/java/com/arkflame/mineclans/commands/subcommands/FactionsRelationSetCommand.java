package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.SetRelationResult;
import com.arkflame.mineclans.api.results.SetRelationResult.SetRelationResultState;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public class FactionsRelationSetCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        String basePath = "factions.relation_set.";
        if (!args.hasArg(1)) {
            ChatColors.sendMessage(player, messages.getText(basePath + "usage"));
            return;
        }
        String relationType = args.getText(0);
        String otherFactionName = args.getText(1);

        MineClans.runDatabaseThenForEntity(player,
                () -> MineClans.getInstance().getAPI().setRelation(player, otherFactionName, relationType), result -> {
        SetRelationResultState state = result.getState();

        switch (state) {
            case INVALID_RELATION_TYPE:
                ChatColors.sendMessage(player, messages.getText(basePath + "invalid_relation_type")
                        .replace("%relation_type%", relationType));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "no_faction"));
                break;
            case SAME_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "same_faction"));
                break;
            case OTHER_FACTION_NOT_FOUND:
                ChatColors.sendMessage(player, messages.getText(basePath + "other_faction_not_found")
                        .replace("%other_faction%", otherFactionName));
                break;
            case ALREADY_RELATION:
                ChatColors.sendMessage(player, messages.getText(basePath + "already_relation")
                        .replace("%other_faction%", otherFactionName).replace("%relation_type%", relationType));
                break;
            case SUCCESS:
                result.getFaction().sendLocalizedMessage(basePath + "success",
                        "%faction%", result.getFaction().getName(), "%other_faction%", otherFactionName,
                        "%relation_type%", relationType);
                result.getOtherFaction().sendLocalizedMessage(basePath + "success_other",
                        "%faction%", otherFactionName, "%other_faction%", result.getFaction().getName(),
                        "%relation_type%", relationType);

                RelationType relationType1 = result.getRelation();
                RelationType relationType2 = result.getOtherRelation();

                if (relationType1 == relationType2 && relationType1 == RelationType.ALLY) {
                    result.getFaction().sendLocalizedMessage(basePath + "now_allies");
                    result.getOtherFaction().sendLocalizedMessage(basePath + "now_allies");
                } else {
                    result.getFaction().sendLocalizedMessage(basePath + "now_enemies");
                    result.getOtherFaction().sendLocalizedMessage(basePath + "now_enemies");
                }
                break;
            default:
                ChatColors.sendMessage(player, messages.getText(basePath + "unexpected_error"));
                break;
        }
        });
    }
}
