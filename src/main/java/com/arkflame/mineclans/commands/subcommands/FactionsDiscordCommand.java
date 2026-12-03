package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DiscordResult;
import com.arkflame.mineclans.api.results.DiscordResult.DiscordResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Titles;

public class FactionsDiscordCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        
        // Replacing DisbandResult with DiscordResult
        DiscordResult discordResult = MineClans.getInstance().getAPI().setDiscord(player, args.getText(1));
        DiscordResultState state = discordResult.getState();
        String basePath = "factions.discord.";
        Faction faction = discordResult.getFaction();

        switch (state) {
            case ERROR:
            case INVALID_DISCORD_LINK:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "invalid_discord"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_faction"));
                break;
            case SUCCESS:
                Titles.sendTitle(player,
                        messages.getText(basePath + "title").replace("%faction%", faction.getDisplayName()),
                        messages.getText(basePath + "subtitle").replace("%faction%", faction.getDisplayName()),
                        10, 20, 10);
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                break;
            default:
                break;
        }
    }
}
