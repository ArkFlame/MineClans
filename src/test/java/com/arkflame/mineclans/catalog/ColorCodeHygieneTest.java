package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Colour-code hygiene for every player-facing catalog value. A value may use {@code &x} legacy codes, {@code &#RRGGBB}
 * hex codes (1.16+) and {@code &} escapes that are not codes are forbidden. Rejected patterns:
 * <ul>
 * <li>{@code &&}: a doubled ampersand renders a literal ampersand plus a stray code marker.</li>
 * <li>{@code &} followed by something that is neither a legacy code nor {@code #}: a typo that shows as text.</li>
 * <li>{@code &#} not followed by exactly six hex digits: an unfinished hex colour.</li>
 * </ul>
 */
public class ColorCodeHygieneTest {
    private static final Pattern STRAY_AMPERSAND = Pattern.compile("&(?![0-9a-fk-orA-FK-OR#])");
    private static final Pattern BAD_HEX = Pattern.compile("&#(?![0-9a-fA-F]{6})");
    private static final String[] CATALOGS = {"messages.yml", "lang/en.yml", "lang/es.yml"};

    @Test
    public void catalogValuesUseOnlyWellFormedColorCodes() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String catalog : CATALOGS) {
            Map<String, String> values = CatalogFixtures.flatten(CatalogFixtures.load(catalog));
            for (Map.Entry<String, String> entry : values.entrySet()) {
                for (String problem : problemsIn(entry.getValue())) {
                    problems.add(catalog + " " + entry.getKey() + ": " + problem);
                }
            }
        }
        assertTrue("malformed colour codes:\n" + String.join("\n", problems), problems.isEmpty());
    }

    @Test
    public void detectorFlagsEachBadPattern() {
        assertEquals(1, problemsIn("a && b").size());
        assertEquals(1, problemsIn("&zoops").size());
        assertEquals(1, problemsIn("&#12345 tail").size());
        assertEquals(0, problemsIn("&#FF00aa&lBold &7grey &rreset").size());
        assertEquals(0, problemsIn("%label%: &a%value%").size());
    }

    /** Returns one message per malformed colour construct in {@code text}. */
    static List<String> problemsIn(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        if (text.contains("&&")) {
            out.add("doubled ampersand");
        }
        if (STRAY_AMPERSAND.matcher(text.replace("&&", "")).find()) {
            out.add("stray ampersand in " + text);
        }
        if (BAD_HEX.matcher(text).find()) {
            out.add("hex colour without six digits in " + text);
        }
        return out;
    }
}
