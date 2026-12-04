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
        Location location = player.getLocation();
        Consumer<String> callback = (serverName) ->
                // The API call dispatches a cancellable HomeChangeEvent and blocks on it, so it runs on the database
                // lane, never on the player's region. The reply goes back to the region. See PERFORMANCE.md 13.
                MineClans.runDatabaseThenForEntity(player,
                        () -> MineClans.getInstance().getAPI().setHome(player, new LocationData(location, serverName)),
                        result -> showResult(player, result));

        if (MineClans.getInstance().getConfig().getBoolean("bungee")) {
            MineClans.getInstance().getBungeeUtil().getCurrentServer(player, callback);
        } else {
            callback.accept(null);
        }
    }

    private static void showResult(Player player, SetHomeResult result) {
        String basePath = "factions.sethome.";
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
    }
}
