package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/**
 * Guards the player-visible catalogs against the old product name. The bare word
 * "Factions" must not reach players; placeholders ({@code %factions_tag%}), command
 * names ({@code /factions}) and catalog keys ({@code factions.claim.success}) are fine.
 */
public class CatalogWordingTest {
    private static final String[] CATALOGS = {"messages.yml", "lang/en.yml", "lang/es.yml", "menus.yml"};

    /** Exact catalog values that may keep the old word. Empty on purpose: add a value only with a reason. */
    private static final Set<String> WHITELIST = Collections.emptySet();

    /** Matches the word as a player reads it, not inside a placeholder, command or identifier. */
    private static final Pattern BARE_FACTIONS = Pattern.compile(
            "(?<![%/_\\w.])factions(?![\\w%.])", Pattern.CASE_INSENSITIVE);

    @Test
    public void noCatalogValueUsesTheBareFactionsWord() throws Exception {
        List<String> offenders = new ArrayList<>();
        for (String catalog : CATALOGS) {
            YamlConfiguration yaml = load(catalog);
            for (String key : yaml.getKeys(true)) {
                for (String value : valuesOf(yaml.get(key))) {
                    if (!WHITELIST.contains(value) && BARE_FACTIONS.matcher(value).find()) {
                        offenders.add(catalog + ": " + key + " = " + value);
                    }
                }
            }
        }
        assertTrue("Player-visible text still says Factions: " + offenders, offenders.isEmpty());
    }

    @Test
    public void pluginDescriptionsUseTheClanWording() throws Exception {
        YamlConfiguration plugin = load("plugin.yml");
        for (String key : plugin.getKeys(true)) {
            if (key.endsWith(".description")) {
                String text = plugin.getString(key, "");
                assertTrue(key + ": " + text, !BARE_FACTIONS.matcher(text).find());
            }
        }
    }

    @Test
    public void englishAndSpanishCatalogsDefineTheSameKeys() throws Exception {
        Set<String> english = leafKeys(load("lang/en.yml"));
        Set<String> spanish = leafKeys(load("lang/es.yml"));
        assertEquals(new TreeSet<>(english), new TreeSet<>(spanish));
    }

    @Test
    public void defaultMessagesMatchTheEnglishCatalog() throws Exception {
        Set<String> messages = leafKeys(load("messages.yml"));
        Set<String> english = leafKeys(load("lang/en.yml"));
        assertEquals(new TreeSet<>(messages), new TreeSet<>(english));
    }

    @Test
    public void detectorFlagsPlayerFacingWordButNotIdentifiers() {
        assertTrue(BARE_FACTIONS.matcher("Welcome to Factions!").find());
        assertTrue(BARE_FACTIONS.matcher("the factions list").find());
        assertTrue(!BARE_FACTIONS.matcher("%factions_tag%").find());
        assertTrue(!BARE_FACTIONS.matcher("/factions").find());
        assertTrue(!BARE_FACTIONS.matcher("factions.claim.success").find());
        assertTrue(!BARE_FACTIONS.matcher("mineclans_factions").find());
    }

    private static Set<String> leafKeys(YamlConfiguration yaml) {
        Set<String> keys = new HashSet<>();
        for (String key : yaml.getKeys(true)) {
            if (!yaml.isConfigurationSection(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static List<String> valuesOf(Object value) {
        if (value instanceof String) {
            return Collections.singletonList((String) value);
        }
        if (value instanceof List) {
            List<String> strings = new ArrayList<>();
            for (Object item : (List<?>) value) {
                if (item instanceof String) {
                    strings.add((String) item);
                }
            }
            return strings;
        }
        return Collections.emptyList();
    }

    private static YamlConfiguration load(String resource) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                CatalogWordingTest.class.getClassLoader().getResourceAsStream(resource), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
