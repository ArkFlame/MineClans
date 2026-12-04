package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.events.EventObjective;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsEventCommand {

    public static void onCommand(Player player, ModernArguments args) {
        MineClans plugin = MineClans.getInstance();
        String basePath = "factions.event.";
        FileConfiguration config = plugin.getConfig();
        if (!config.getBoolean("events.enabled")) {
            ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "disabled"));
            return;
        }
        ClanEventScheduler eventScheduler = plugin.getClanEventScheduler();

        if (args.hasArg(1)) {
            if (args.getText(1).equalsIgnoreCase("start")) {
                if (player.hasPermission("mineclans.events.start")) {
                    startEvent(player, eventScheduler);
                } else {
                    ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "no_permission_start"));
                }
                return;
            } else if (args.getText(1).equalsIgnoreCase("end")) {
                if (player.hasPermission("mineclans.events.end")) {
                    endEvent(player, eventScheduler);
                } else {
                    ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "no_permission_end"));
                }
                return;
            } else if (args.getText(1).equalsIgnoreCase("bases")) {
                showBases(player, eventScheduler, plugin);
                return;
            }
        } else {
            showEventStatus(player, eventScheduler, plugin);
            return;
        }

        return;
    }

    /** {@code /f events bases}: the nearest enemy clan homes, while a base-reveal event is running. Cache only. */
    private static void showBases(Player player, ClanEventScheduler eventScheduler, MineClans plugin) {
        String basePath = "factions.event.";
        ClanEvent current = eventScheduler.getEvent();
        if (current == null || !current.isActive() || !current.isBaseReveal()) {
            ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "bases-inactive"));
            return;
        }
        org.bukkit.Location at = player.getLocation();
        java.util.List<String> lines = com.arkflame.mineclans.events.BaseRevealRules.hintLines(
                com.arkflame.mineclans.events.BaseRevealHint.enemyHomes(plugin, player), at.getX(), at.getZ(),
                at.getYaw(), com.arkflame.mineclans.events.BaseRevealRules.LIST_COUNT);
        if (lines.isEmpty()) {
            ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "bases-none"));
            return;
        }
        ChatColors.sendMessage(player, plugin.getMessages(player).getText(basePath + "bases-header"));
        for (String line : lines) {
            ChatColors.sendMessage(player, line);
        }
    }

    private static void showEventStatus(Player player, ClanEventScheduler eventScheduler, MineClans plugin) {
        ClanEvent currentEvent = eventScheduler.getEvent();
        ClanEvent nextEvent = eventScheduler.getNextEvent();
        StringBuilder message = new StringBuilder();
        String basePath = "factions.event.";

        if (currentEvent != null) {
            String currentEventName = currentEvent.getName();
            String timeLeftFormatted = eventScheduler.getTimeLeftFormatted();
            Faction faction = plugin.getAPI().getFaction(player);

            message.append(plugin.getMessages(player).getText(basePath + "current_event")
                    .replace("%event%", currentEventName)
                    .replace("%time%", timeLeftFormatted));

            if (faction != null) {
                message.append("\n").append(plugin.getMessages(player).getText(basePath + "faction_progress"));
                for (EventObjective objective : currentEvent.getObjectives()) {
                    String type = plugin.getMessages(player).getText(basePath + "objective_types." + objective.getType().name());
                    String progressBar = objective.getProgressBar(faction, 20);
                    String progressPercentage = objective.getProgressPercentage(faction) + "%";
                    message.append(plugin.getMessages(player).getText(basePath + "event_objective")
                            .replace("%type%", type)
                            .replace("%progress%", progressBar)
                            .replace("%percentage%", progressPercentage));
                }
            } else {
                message.append(plugin.getMessages(player).getText(basePath + "not_in_faction"));
            }
        } else if (nextEvent != null) {
            String nextEventName = nextEvent.getName();
            String timeLeftFormatted = eventScheduler.getTimeLeftFormatted();

            message.append(plugin.getMessages(player).getText(basePath + "next_event")
                    .replace("%event%", nextEventName)
                    .replace("%time%", timeLeftFormatted));
        } else {
            message.append(plugin.getMessages(player).getText(basePath + "no_events_scheduled"));
        }

        ChatColors.sendMessage(player, message.toString());
    }

    private static void startEvent(Player player, ClanEventScheduler eventScheduler) {
        ClanEvent nextEvent = eventScheduler.getNextEvent();
        String basePath = "factions.event.";
        if (nextEvent != null) {
            eventScheduler.startEvent();
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "start_success")
                    .replace("%event%", nextEvent.getName()));
        } else {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_event_scheduled"));
        }
    }

    private static void endEvent(Player player, ClanEventScheduler eventScheduler) {
        ClanEvent currentEvent = eventScheduler.getEvent();
        String basePath = "factions.event.";
        if (currentEvent != null) {
            MineClans.getInstance().getClanEventManager().stopCurrentEvent();
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "end_success")
                    .replace("%event%", currentEvent.getName()));
        } else {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_event_running"));
        }
    }
}
