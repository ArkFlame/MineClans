package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Wording and format checks for the messages of the newer features (chat history, claim alerts, kill milestones,
 * slow chat, trust, and the disband confirmation). Every message in these sections must use the shared style: a leading
 * color code, no template braces, no unpaired {@code %} tokens, and Spanish accents and punctuation where English uses
 * them. Parity of keys and placeholders between en and es is checked by {@link LangParityTest}.
 */
public class NewFeatureCatalogTest {

    private static final String[] PREFIXES = {
        "features.chat-history.",
        "features.claim-alerts.",
        "features.kill-milestones.",
        "features.slow-chat.",
        "features.trust.",
        "factions.disband.",
    };

    private static final Pattern PLACEHOLDER = Pattern.compile("%[A-Za-z_][A-Za-z0-9_]*%");

    /** Unaccented Spanish forms that must not appear, paired with the accented form they should be. */
    private static final String[][] SPANISH_ACCENTS = {
        { "pagina", "página" },
        { "Pagina", "Página" },
    };

    @Test
    public void newFeatureMessagesHaveTheSharedFormat() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String resource : new String[] { "lang/en.yml", "lang/es.yml" }) {
            Map<String, String> leaves = CatalogFixtures.flatten(CatalogFixtures.load(resource));
            for (Map.Entry<String, String> entry : leaves.entrySet()) {
                if (!inNewFeature(entry.getKey())) {
                    continue;
                }
                checkFormat(resource, entry.getKey(), entry.getValue(), problems);
            }
        }
        assertTrue("catalog format problems:\n" + String.join("\n", problems), problems.isEmpty());
    }

    @Test
    public void spanishPunctuationAndAccentsMatchTheEnglishLine() throws Exception {
        Map<String, String> english = CatalogFixtures.flatten(CatalogFixtures.load("lang/en.yml"));
        Map<String, String> spanish = CatalogFixtures.flatten(CatalogFixtures.load("lang/es.yml"));
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, String> entry : spanish.entrySet()) {
            String key = entry.getKey();
            if (!inNewFeature(key)) {
                continue;
            }
            String es = entry.getValue();
            for (String[] pair : SPANISH_ACCENTS) {
                if (!pair[0].equals(pair[1]) && es.contains(pair[0])) {
                    problems.add(key + " uses \"" + pair[0] + "\" where \"" + pair[1] + "\" is correct");
                }
            }
            String en = english.get(key);
            // A Spanish exclamation mark opens with an inverted one, as in "¡...!".
            if (en != null && stripColors(en).endsWith("!") && !es.contains("¡")) {
                problems.add(key + " ends with ! in English but Spanish has no opening ¡");
            }
        }
        assertTrue("spanish wording problems:\n" + String.join("\n", problems), problems.isEmpty());
    }

    private static void checkFormat(String resource, String key, String text, List<String> problems) {
        String where = resource + " " + key;
        if (text.trim().isEmpty()) {
            problems.add(where + " is blank");
            return;
        }
        if (text.indexOf('{') >= 0 || text.indexOf('}') >= 0) {
            problems.add(where + " has a raw brace token: " + text);
        }
        if (!text.startsWith("&") && !text.startsWith("§")) {
            // Multi-line list values carry their own color per line; a single text must open with one.
            problems.add(where + " does not start with a color code: " + text);
        }
        String withoutTokens = PLACEHOLDER.matcher(text).replaceAll("");
        if (withoutTokens.indexOf('%') >= 0) {
            problems.add(where + " has an unpaired % token: " + text);
        }
        if (!text.equals(text.trim())) {
            problems.add(where + " has leading or trailing space");
        }
        if (text.contains("  ")) {
            problems.add(where + " has a double space");
        }
    }

    private static boolean inNewFeature(String key) {
        for (String prefix : PREFIXES) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static String stripColors(String text) {
        Matcher matcher = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]").matcher(text);
        return matcher.replaceAll("");
    }
}
