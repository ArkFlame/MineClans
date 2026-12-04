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
        Consumer<String> callback = (serverName) -> {
            LocationData data = new LocationData(location, serverName);
            com.arkflame.mineclans.models.FactionPlayer member =
                    MineClans.getInstance().getFactionPlayerManager().getIfCached(player.getUniqueId());
            com.arkflame.mineclans.models.Faction clan = member == null ? null : member.getFaction();
            if (clan == null) {
                MineClans.runDatabaseThenForEntity(player,
                        () -> MineClans.getInstance().getAPI().setHome(player, data),
                        result -> showResult(player, result));
                return;
            }
            // Dispatch the cancellable event without blocking anyone, then do the database work on the database
            // lane. Waiting for the primary thread inside the database lane stalled the reply for seconds on Folia.
            com.arkflame.mineclans.api.events.EventDispatcher.fireCancellableAsync(
                    new com.arkflame.mineclans.api.events.HomeChangeEvent(player, clan,
                            com.arkflame.mineclans.api.events.HomeChangeEvent.Action.SET, data))
                    .whenComplete((cancelled, error) -> {
                        if (error == null && Boolean.TRUE.equals(cancelled)) {
                            MineClans.runForEntity(player, () -> showResult(player,
                                    new com.arkflame.mineclans.api.results.SetHomeResult(
                                            com.arkflame.mineclans.api.results.SetHomeResult.SetHomeResultState.CANCELLED)));
                            return;
                        }
                        MineClans.runDatabaseThenForEntity(player,
                                () -> MineClans.getInstance().getAPI().setHomeAfterEvent(player, data),
                                result -> showResult(player, result));
                    });
        };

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
