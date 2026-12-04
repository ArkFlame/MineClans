package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/**
 * Every primary /f subcommand must be documented in both shipped catalogs: the help
 * page shows "factions.help.usage.&lt;name&gt;" as the description of its usage line.
 * Tab completion is built from the same registry, so this also keeps it complete.
 */
public class FactionsSubcommandCatalogTest {
    private static final String[] LANGUAGES = {"en", "es"};
    private static final String USAGE_PREFIX = "factions.help.usage.";

    @Test
    public void everyPrimarySubcommandHasAHelpUsageInEnglishAndSpanish() throws Exception {
        TreeSet<String> names = primarySubcommands();
        assertTrue("registry must not be empty", names.size() > 40);
        List<String> missing = new ArrayList<>();
        for (String language : LANGUAGES) {
            YamlConfiguration catalog = load("lang/" + language + ".yml");
            for (String name : names) {
                String text = catalog.getString(USAGE_PREFIX + name);
                if (text == null || text.trim().isEmpty()) {
                    missing.add(language + ": " + USAGE_PREFIX + name);
                }
            }
        }
        assertTrue("missing help usage keys: " + missing, missing.isEmpty());
    }

    @Test
    public void helpPageLineKeysExistInBothCatalogs() throws Exception {
        for (String language : LANGUAGES) {
            YamlConfiguration catalog = load("lang/" + language + ".yml");
            for (String key : new String[] {"header", "line", "footer"}) {
                assertNotNull(language + " factions.help." + key, catalog.getString("factions.help." + key));
            }
        }
    }

    /** Primary names only: aliases such as "d" or "near" share a command object and are not listed on their own. */
    @SuppressWarnings("unchecked")
    private static TreeSet<String> primarySubcommands() throws Exception {
        Field registry = FactionsCommand.class.getDeclaredField("COMMANDS");
        registry.setAccessible(true);
        TreeSet<String> names = new TreeSet<>();
        for (Map.Entry<String, ?> entry : ((Map<String, ?>) registry.get(null)).entrySet()) {
            Field nameField = entry.getValue().getClass().getDeclaredField("name");
            nameField.setAccessible(true);
            String primary = (String) nameField.get(entry.getValue());
            if (entry.getKey().equals(primary)) {
                names.add(primary);
            }
        }
        return names;
    }

    private static YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                FactionsSubcommandCatalogTest.class.getClassLoader().getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
