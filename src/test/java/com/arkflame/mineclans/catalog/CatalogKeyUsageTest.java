package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Checks catalog keys against the code that reads them. A key passed to {@code getText("...")} as a literal must
 * exist in lang/en.yml and lang/es.yml, and so must every key that sits under a namespace the code references
 * literally. Keys built at runtime (a prefix plus a variable) are not checked key by key; their prefixes are listed in
 * {@link #DYNAMIC_PREFIXES} so the audit in docs/HANDOFF.md can tell them apart from unreferenced keys.
 */
public class CatalogKeyUsageTest {
    /** A whole literal first argument: a prefix followed by {@code + variable} does not match. */
    private static final Pattern STATIC_KEY = Pattern.compile("getText\\(\\s*\"([a-z][a-z0-9_.\\-]*)\"\\s*[,)]");
    private static final String[] CATALOGS = {"lang/en.yml", "lang/es.yml"};
    private static final Path SOURCES = Paths.get("src", "main", "java");

    /** Prefixes that code builds at runtime (prefix + variable). Keys under them are never reported as unused. */
    static final String[] DYNAMIC_PREFIXES = {
            "features.perks.", "features.war.", "features.upgrades.", "holograms.upgrade-names.",
            "menus.upgrades.label.", "menus.upgrades.icon.", "menus.upgrades.next_effect.",
            "features.event.objective_type", "usage."
    };

    @Test
    public void everyLiteralKeyExistsInEnAndEs() throws Exception {
        Set<String> referenced = literalKeys();
        List<String> problems = new ArrayList<>();
        for (String catalog : CATALOGS) {
            Map<String, String> leaves = CatalogFixtures.flatten(CatalogFixtures.load(catalog));
            for (String key : referenced) {
                if (!leaves.containsKey(key)) {
                    problems.add(catalog + " is missing the literal key " + key);
                }
            }
        }
        assertTrue("Literal catalog keys missing:\n" + String.join("\n", problems), problems.isEmpty());
    }

    @Test
    public void everyKeyUnderAReferencedNamespaceExistsInEnAndEs() throws Exception {
        Set<String> namespaces = new TreeSet<>();
        for (String key : literalKeys()) {
            namespaces.add(key.split("\\.")[0]);
        }
        Map<String, String> source = CatalogFixtures.flatten(CatalogFixtures.load("messages.yml"));
        Map<String, Map<String, String>> translations = new java.util.TreeMap<>();
        for (String catalog : CATALOGS) {
            translations.put(catalog, CatalogFixtures.flatten(CatalogFixtures.load(catalog)));
        }
        List<String> problems = new ArrayList<>();
        for (String key : source.keySet()) {
            if (!namespaces.contains(key.split("\\.")[0])) continue;
            for (Map.Entry<String, Map<String, String>> catalog : translations.entrySet()) {
                if (!catalog.getValue().containsKey(key)) {
                    problems.add(catalog.getKey() + " is missing " + key);
                }
            }
        }
        assertTrue("Keys under referenced namespaces missing from en/es:\n" + String.join("\n", problems),
                problems.isEmpty());
    }

    /** Every literal key passed to getText in the main sources. */
    static Set<String> literalKeys() throws IOException {
        Set<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                Matcher matcher = STATIC_KEY.matcher(text);
                while (matcher.find()) {
                    keys.add(matcher.group(1));
                }
            }
        }
        return keys;
    }
}
