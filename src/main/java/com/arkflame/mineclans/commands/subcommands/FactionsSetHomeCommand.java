package com.arkflame.mineclans.commands.subcommands;

import java.util.function.Consumer;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.SetHomeResult;
import com.arkflame.mineclans.utils.LocationData;

public class FactionsSetHomeCommand {
    public static void onCommand(Player player) {
        String basePath = "factions.sethome.";
        Location location = player.getLocation();
        Consumer<String> callback = (serverName) -> {
            SetHomeResult result = MineClans.getInstance().getAPI().setHome(player, new LocationData(location, serverName));

            switch (result.getState()) {
                case NO_PERMISSION:
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                    break;
                case SUCCESS:
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                    break;
                case ERROR:
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                    break;
                case NOT_IN_FACTION:
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                    break;
                case AT_ENEMY_CLAIM:
                    ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "at_enemy_claim"));
                    break;
                default:
                    break;
            }
        };
        
        if (MineClans.getInstance().getConfig().getBoolean("bungee")) {
            MineClans.getInstance().getBungeeUtil().getCurrentServer(player, callback);
        } else {
            callback.accept(null);
        }
    }
}
