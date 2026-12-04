package com.arkflame.mineclans.catalog;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/** Shared loading of the bundled catalogs (messages.yml, lang/en.yml, lang/es.yml) for the catalog tests. */
final class CatalogFixtures {
    private CatalogFixtures() {
    }

    static YamlConfiguration load(String resource) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                CatalogFixtures.class.getClassLoader().getResourceAsStream(resource), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    /** Every leaf key of the catalog, mapped to its text. Lists are joined so their codes and placeholders count. */
    static Map<String, String> flatten(YamlConfiguration yaml) {
        Map<String, String> leaves = new TreeMap<>();
        for (String key : yaml.getKeys(true)) {
            Object value = yaml.get(key);
            if (value instanceof ConfigurationSection) {
                continue;
            }
            if (value instanceof List) {
                leaves.put(key, String.join("\n", castStrings((List<?>) value)));
            } else if (value != null) {
                leaves.put(key, String.valueOf(value));
            }
        }
        return leaves;
    }

    private static List<String> castStrings(List<?> values) {
        List<String> out = new ArrayList<>();
        for (Object value : values) {
            out.add(String.valueOf(value));
        }
        return Collections.unmodifiableList(out);
    }
}
