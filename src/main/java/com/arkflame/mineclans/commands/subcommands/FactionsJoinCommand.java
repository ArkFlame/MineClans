package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.JoinResult;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.WelcomeService;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

public class FactionsJoinCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        String factionName = args.getText(1);
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().join(player, factionName), joinResult -> {
        Faction faction = joinResult.getFaction();
        String basePath = "factions.join.";

        switch (joinResult.getState()) {
            case BANNED:
                ChatColors.sendMessage(player, messages.getText("factions.join.banned"));
                break;
            case COOLDOWN:
                player.sendMessage(messages.getText("features.rejoin.cooldown"));
                break;
            case FACTION_FULL:
                player.sendMessage(MineClans.getInstance().getMessages(player).getText("features.upgrades.member-cap"));
                break;
            case ALREADY_HAVE_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "already_in_faction"));
                break;
            case NOT_INVITED:
                ChatColors.sendMessage(player, messages.getText(basePath + "not_invited"));
                break;
            case CANCELLED:
                ChatColors.sendMessage(player, messages.getText(basePath + "cancelled"));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "no_faction"));
                break;
            case NULL_NAME:
                ChatColors.sendMessage(player, messages.getText(basePath + "usage"));
                break;
            case SUCCESS:
                sendJoinTitle(player, messages, faction);
                MelodyUtil.playMelody(MineClans.getInstance(), player, Melody.FACTION_JOIN_MELODY);
                ChatColors.sendMessage(player, messages.getText(basePath + "success")
                        .replace("%faction%", factionName));
                faction.sendLocalizedMessage(basePath + "faction_joined", "%player%", player.getName());
                break;
            default:
                break;
        }
        });
    }

    /** The clan's own welcome title when it is set and the feature is on, otherwise the generic join title. */
    private static void sendJoinTitle(Player player, ConfigWrapper messages, Faction faction) {
        WelcomeService welcome = MineClans.getInstance().getWelcomeService();
        WelcomeService.Text text = welcome != null && welcome.enabled() ? welcome.messageOf(faction.getId()) : null;
        if (text == null) {
            Titles.sendTitle(player,
                    messages.getText("factions.join.title").replace("%faction%", faction.getDisplayName()),
                    messages.getText("factions.join.subtitle").replace("%faction%", faction.getDisplayName()),
                    10, 20, 10);
            return;
        }
        int[] times = welcome.titleTimes();
        Titles.sendTitle(player,
                expandWelcome(text.title, player, faction),
                expandWelcome(text.subtitle, player, faction),
                times[0], times[1], times[2]);
    }

    private static String expandWelcome(String template, Player player, Faction faction) {
        return template.replace("%faction%", faction.getDisplayName()).replace("%player%", player.getName());
    }
}
