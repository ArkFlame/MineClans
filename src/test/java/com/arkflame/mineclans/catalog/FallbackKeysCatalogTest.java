package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/**
 * Fallback texts that reach players (unknown clan names, empty headquarters coordinates) are catalog keys, so a
 * Spanish viewer never sees the English placeholder. Every catalog must define them with a non-blank value.
 */
public class FallbackKeysCatalogTest {
    private static final String[] CATALOGS = {"messages.yml", "lang/en.yml", "lang/es.yml"};
    private static final String[] KEYS = {"factions.unknown_clan", "factions.who.no_hq"};

    @Test
    public void everyCatalogDefinesTheFallbackKeysWithText() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String catalog : CATALOGS) {
            YamlConfiguration yaml = load(catalog);
            for (String key : KEYS) {
                String text = yaml.getString(key);
                if (text == null || text.trim().isEmpty()) {
                    problems.add(catalog + " is missing " + key);
                }
            }
        }
        assertTrue("Fallback keys missing from catalogs:\n" + String.join("\n", problems), problems.isEmpty());
    }

    @Test
    public void spanishHeadquartersFallbackIsLocalised() throws Exception {
        String spanish = load("lang/es.yml").getString("factions.who.no_hq");
        assertFalse("es.yml must not reuse the English N/A placeholder for the headquarters fallback",
                "N/A".equals(spanish));
    }

    private static YamlConfiguration load(String resource) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                FallbackKeysCatalogTest.class.getClassLoader().getResourceAsStream(resource), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
