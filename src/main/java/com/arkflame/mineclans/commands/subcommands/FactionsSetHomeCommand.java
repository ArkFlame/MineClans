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
                                () -> {
                                    SetHomeResult result = MineClans.getInstance().getAPI()
                                            .setHomeAfterEvent(player, data);
                                    if (result.getState() == SetHomeResult.SetHomeResultState.SUCCESS) {
                                        mirrorToHomesDashboard(clan, data);
                                    }
                                    return result;
                                },
                                result -> showResult(player, result));
                    });
        };

        if (MineClans.getInstance().getConfig().getBoolean("bungee")) {
            MineClans.getInstance().getBungeeUtil().getCurrentServer(player, callback);
        } else {
            callback.accept(null);
        }
    }

    /**
     * Keeps the /home dashboard in step with the clan home: it keeps its homes in separate storage, so without this a
     * later /sethome would not show there. Best effort on the database lane; a failure only logs.
     */
    private static void mirrorToHomesDashboard(com.arkflame.mineclans.models.Faction clan, LocationData data) {
        MineClans plugin = MineClans.getInstance();
        try {
            if (!plugin.getConfigService().isEnabled("homes")
                    || data.getWorldName().indexOf(',') >= 0 || data.getServerName().indexOf(',') >= 0) {
                return;
            }
            java.util.Map<String, String> homes = plugin.getDatabaseProvider().getFactionDAO()
                    .getFeatures(clan.getId(), "home");
            if (homes.containsKey("home")
                    || homes.size() < com.arkflame.mineclans.features.HomesFeature.slotsFor(plugin, clan)) {
                plugin.getDatabaseProvider().getFactionDAO().setFeature(clan.getId(), "home", "home",
                        com.arkflame.mineclans.utils.LocationUtil.locationDataToString(data));
            }
        } catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans could not mirror the clan home", error);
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
