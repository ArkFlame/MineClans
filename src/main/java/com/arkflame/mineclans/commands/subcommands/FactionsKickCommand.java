package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.MineClans;

public class FactionsKickCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String playerName = args.getText(1);
        if (!com.arkflame.mineclans.services.RoleGate.allowed(player, "kick")) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player)
                    .getText("factions.kick.not_moderator"));
            return;
        }
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().kick(player, playerName), kickResult -> {
        String basePath = "factions.kick.";

        switch (kickResult.getState()) {
            case SUCCESS:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success").replace("%player%", playerName));
                MineClans.getInstance().getSounds().playKick(player);
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case NOT_MODERATOR:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_moderator"));
                break;
            case PLAYER_NOT_FOUND:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "player_not_found"));
                break;
            case SUPERIOR_RANK:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "superior_rank"));
                break;
            case NOT_YOURSELF:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_yourself"));
                break;
            case ALREADY_KICKED:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "already_kicked"));
                break;
            case DIFFERENT_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "different_faction"));
                break;
            case ERROR:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                break;
            case FACTION_OWNER:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "faction_owner"));
                break;
            case LAST_MEMBER:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("factions.last_member"));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_faction"));
                break;
            default:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                break;
        }
        });
    }
}
