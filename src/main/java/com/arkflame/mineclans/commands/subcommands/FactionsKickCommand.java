package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.MineClans;

public class FactionsKickCommand {
    /** Longest reason kept; anything past this is cut so one kick cannot flood chat. */
    static final int MAX_REASON_LENGTH = 120;

    public static void onCommand(Player player, ModernArguments args) {
        String playerName = args.getText(1);
        String reason = reason(args);
        if (!com.arkflame.mineclans.services.RoleGate.allowed(player, "kick")) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player)
                    .getText("factions.kick.not_moderator"));
            return;
        }
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().kick(player, playerName), kickResult -> {
        String basePath = "factions.kick.";

        switch (kickResult.getState()) {
            case SUCCESS:
                if (reason.isEmpty()) {
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success").replace("%player%", playerName));
                } else {
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success-reason")
                            .replace("%player%", playerName).replace("%reason%", reason));
                    notifyKicked(playerName, reason);
                }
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

    /**
     * Optional text after the player name, e.g. {@code /f kick Steve griefing the bank}. Colour codes are removed
     * so a kicker cannot print formatted text into the kicked player's chat.
     */
    static String reason(ModernArguments args) {
        String joined = String.join(" ", args.getArgs(2)).replace("&", "").replace("§", "").trim();
        return joined.length() > MAX_REASON_LENGTH ? joined.substring(0, MAX_REASON_LENGTH) : joined;
    }

    /** Tells the kicked player why, when they are online. Runs on their own thread. */
    private static void notifyKicked(String playerName, String reason) {
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            return;
        }
        MineClans.runForEntity(target, () -> ChatColors.sendMessage(target, MineClans.getInstance()
                .getMessages(target).getText("factions.kick.kicked-notice").replace("%reason%", reason)));
    }
}
