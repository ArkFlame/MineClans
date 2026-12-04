package com.arkflame.mineclans.commands;

import java.util.LinkedHashMap;
import java.util.Map;

import org.bukkit.command.CommandSender;

import com.arkflame.mineclans.features.FeatureCommand;
import com.arkflame.mineclans.utils.BrandPlaceholders;

/** Builds the name-to-usage lines that {@code /f help} pages through, for one viewer. */
final class FactionsHelpUsages {

    private FactionsHelpUsages() {
    }

    /**
     * Every subcommand the viewer may see, then every enabled feature not already listed. Each usage starts with the
     * first label left after commands.yml, so /clans is shown when /f is disabled.
     */
    static Map<String, String> build(CommandSender sender) {
        Map<String, String> usages = new LinkedHashMap<>();
        String label = "/" + BrandPlaceholders.label() + " ";
        FactionsSubcommands.COMMANDS.forEach((name, command) -> {
            if (name.equals(command.name) && command.isVisible(sender)) {
                usages.put(name, label + name + (command.arguments.isEmpty() ? "" : " " + command.arguments));
            }
        });
        for (FeatureCommand feature : FactionsFeatureRegistry.load()) {
            if (feature.enabled() && !usages.containsKey(feature.name)) {
                usages.put(feature.name, label + feature.name);
            }
        }
        return usages;
    }
}
