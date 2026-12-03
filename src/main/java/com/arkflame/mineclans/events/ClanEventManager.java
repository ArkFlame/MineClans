package com.arkflame.mineclans.events;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.EventObjectiveType;

import java.util.*;
import java.util.stream.Collectors;

public class ClanEventManager {
    private final JavaPlugin plugin;
    private final Map<String, EventConfig> eventConfigs = new HashMap<>();

    public ClanEventManager(JavaPlugin plugin) {
        this.plugin = plugin;
        loadConfiguration();
    }

    private void loadConfiguration() {
        eventConfigs.clear();
        FileConfiguration config = plugin.getConfig();
        if (!config.getBoolean("events.enabled")) {
            return;
        }
        plugin.saveDefaultConfig();

        ConfigurationSection section = config.getConfigurationSection("events.custom-events");
        if (section == null) {
            return;
        }
        this.eventConfigs
                .putAll(section.getValues(false).entrySet().stream()
                        .collect(Collectors.toMap(
                                Map.Entry::getKey,
                                e -> {
                                    String path = "events.custom-events." + e.getKey();
                                    String name = config.getString(path + ".name");
                                    String description = config.getString(path + ".description");

                                    Map<EventObjectiveType, Integer> objectives = new HashMap<>();
                                    ConfigurationSection objectivesSection = config
                                            .getConfigurationSection(path + ".objectives");
                                    if (objectivesSection != null) {
                                        for (String objectiveKey : objectivesSection.getKeys(false)) {
                                            try {
                                                EventObjectiveType objectiveType = EventObjectiveType
                                                        .valueOf(objectiveKey.toUpperCase());
                                                int objectiveValue = objectivesSection.getInt(objectiveKey);
                                                objectives.put(objectiveType, objectiveValue);
                                            } catch (IllegalArgumentException ex) {
                                                // Handle invalid objective type
                                                System.err.println("Invalid objective type: " + objectiveKey);
                                            }
                                        }
                                    }

                                    List<String> commands = config.getStringList(path + ".rewards.commands");
                                    int deposit = config.getInt(path + ".rewards.deposit");
                                    return new EventConfig(name, description, objectives, commands, deposit);
                                })));

    }

    public Map<String, EventConfig> getEventConfigs() {
        return eventConfigs;
    }

    /** Re-reads events.yml; invalid objective names are skipped by the parser. */
    public void reload() {
        loadConfiguration();
    }

    public void startEvent(String eventName) {
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("events.enabled")) {
            return;
        }
        EventConfig config = eventConfigs.get(eventName);
        if (config != null) {
            ClanEventScheduler clanEventScheduler = MineClans.getInstance().getClanEventScheduler();
            clanEventScheduler.setEvent(RandomEventFactory.createEventFromConfig(config));
            clanEventScheduler.getEvent().startEvent();
        }
    }

    public void stopCurrentEvent() {
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("events.enabled")) {
            return;
        }
        ClanEventScheduler clanEventScheduler = MineClans.getInstance().getClanEventScheduler();
        ClanEvent currentEvent = clanEventScheduler.getEvent();

        if (currentEvent != null) {
            clanEventScheduler.setEvent(null);
            currentEvent.finish(null);
        }
    }
}
