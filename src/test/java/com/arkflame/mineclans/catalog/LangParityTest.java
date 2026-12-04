package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/**
 * Keeps lang/es.yml in step with lang/en.yml, key by key: the same leaf keys exist in both, each key has the
 * same {@code %placeholder%} set, and each key has the same number of color codes ({@code &x} or {@code §x}).
 * A translated line may move a placeholder or reorder colored spans, so only the multiset of codes is compared
 * for the count, and the placeholder set is compared as a set.
 */
public class LangParityTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("%[A-Za-z_][A-Za-z0-9_]*%");
    private static final Pattern COLOR_CODE = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]");

    @Test
    public void spanishKeysMatchEnglishPlaceholdersAndColorCodes() throws Exception {
        Map<String, String> english = CatalogFixtures.flatten(CatalogFixtures.load("lang/en.yml"));
        Map<String, String> spanish = CatalogFixtures.flatten(CatalogFixtures.load("lang/es.yml"));
        List<String> problems = new ArrayList<>();

        for (String key : english.keySet()) {
            if (!spanish.containsKey(key)) {
                problems.add("missing in es: " + key);
                continue;
            }
            String en = english.get(key);
            String es = spanish.get(key);
            Set<String> enPlaceholders = placeholders(en);
            Set<String> esPlaceholders = placeholders(es);
            if (!enPlaceholders.equals(esPlaceholders)) {
                problems.add("placeholders differ at " + key + ": en=" + enPlaceholders + " es=" + esPlaceholders);
            }
            int enCodes = count(COLOR_CODE, en);
            int esCodes = count(COLOR_CODE, es);
            if (enCodes != esCodes) {
                problems.add("color codes differ at " + key + ": en=" + enCodes + " es=" + esCodes);
            }
        }
        for (String key : spanish.keySet()) {
            if (!english.containsKey(key)) {
                problems.add("extra key in es: " + key);
            }
        }
        assertTrue("lang/es.yml out of step with lang/en.yml:\n" + String.join("\n", problems), problems.isEmpty());
    }

    private static Set<String> placeholders(String text) {
        Set<String> found = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    private static int count(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int total = 0;
        while (matcher.find()) {
            total++;
        }
        return total;
    }
}
