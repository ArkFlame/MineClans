package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.InviteResult;
import com.arkflame.mineclans.api.results.InviteResult.InviteResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Titles;

public class FactionsInviteCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages();
        if (!args.hasArg(1)) {
            player.sendMessage(messages.getText("factions.invite.usage"));
            return;
        }

        String targetPlayerName = args.getText(1);
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().invite(player, targetPlayerName), inviteResult -> {
        InviteResultState state = inviteResult.getState();
        String basePath = "factions.invite.";

        switch (state) {
            case NO_FACTION:
                player.sendMessage(messages.getText(basePath + "no_faction"));
                break;
            case NO_PERMISSION:
                player.sendMessage(messages.getText(basePath + "no_permission"));
                break;
            case MEMBER_EXISTS:
                player.sendMessage(messages.getText(basePath + "member_exists"));
                break;
            case ALREADY_INVITED:
                player.sendMessage(messages.getText(basePath + "already_invited"));
                break;
            case SUCCESS:
                Faction faction = inviteResult.getFaction();
                Titles.sendTitle(player,
                        messages.getText("factions.invite.title_invited_other").replace("%player%", targetPlayerName),
                        messages.getText("factions.invite.subtitle_invited_other").replace("%player%",
                                targetPlayerName),
                        10, 20, 10);
                player.sendMessage(messages.getText(basePath + "success"));
                FactionPlayer factionPlayer = inviteResult.getPlayer();
                if (factionPlayer != null) {
                    factionPlayer.sendMessage(
                            messages.getText(basePath + "invite_message").replace("%faction%", faction.getDisplayName()));
                }
                break;
            case PLAYER_NOT_FOUND:
                player.sendMessage(messages.getText(basePath + "player_not_found"));
                break;
            default:
                break;
        }
        });
    }
}
