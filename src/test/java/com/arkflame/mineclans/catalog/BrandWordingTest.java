package com.arkflame.mineclans.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.Test;

import com.arkflame.mineclans.utils.BrandPlaceholders;

/**
 * Player-visible wording: the brand placeholders resolve, and the lang files say "clan" (or a placeholder) where the
 * older text said "faction". Internal ids, permission nodes and %faction...% placeholders are allowed.
 */
public class BrandWordingTest {
    private static final String[] VISIBLE_FILES = {
            "src/main/resources/lang/en.yml", "src/main/resources/lang/es.yml", "src/main/resources/messages.yml"};

    /** A value line: "key: value" or a list item "- value". Keys are not visible text. */
    private static final Pattern VALUE_LINE = Pattern.compile("^\\s*(?:[A-Za-z0-9_.\\-]+:\\s+|-\\s+)(.*)$");
    private static final Pattern ALLOWED_TOKENS = Pattern.compile(
            "%[A-Za-z_\\-]*faction[A-Za-z_\\-]*%|\\{[A-Za-z_]*faction[A-Za-z_]*\\}|\\bmineclans\\.[A-Za-z0-9_.\\-]+");
    private static final Pattern FACTION_WORD = Pattern.compile("(?i)\\bfactions?\\b");

    @After
    public void restoreDefaults() {
        BrandPlaceholders.setBrand("MineClans", "clans");
        BrandPlaceholders.setLabel("f");
    }

    @Test
    public void brandPlaceholdersResolveToTheConfiguredNameAndPlural() {
        BrandPlaceholders.setBrand("MineClans", "clans");
        assertEquals("Welcome to MineClans, the clans list.",
                BrandPlaceholders.apply("Welcome to %brand%, the %brand_plural% list."));
        BrandPlaceholders.setBrand("Clans", null);
        assertEquals("Clans clans", BrandPlaceholders.apply("%brand% %brand_plural%"));
    }

    @Test
    public void labelPlaceholderFollowsTheResolvedPrimaryLabel() {
        BrandPlaceholders.setLabel("clans");
        assertEquals("/clans create <name>", BrandPlaceholders.apply("/%label% create <name>"));
        BrandPlaceholders.setLabel("  ");
        assertEquals("f", BrandPlaceholders.label());
    }

    @Test
    public void textWithoutPlaceholdersIsUnchangedAndOnlyDynamicTextIsFlaggedForNoCaching() {
        assertEquals("&cYou are not in a clan.", BrandPlaceholders.apply("&cYou are not in a clan."));
        assertTrue(BrandPlaceholders.isDynamic("/%label% help"));
        assertTrue(BrandPlaceholders.isDynamic("%brand% help"));
        assertFalse(BrandPlaceholders.isDynamic("%faction% help"));
    }

    @Test
    public void lang_files_say_clan_not_faction_in_visible_text() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String file : VISIBLE_FILES) {
            Path path = Paths.get(file);
            int lineNo = 0;
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                lineNo++;
                if (line.trim().startsWith("#")) {
                    continue;
                }
                Matcher value = VALUE_LINE.matcher(line);
                if (!value.matches()) {
                    continue;
                }
                String text = ALLOWED_TOKENS.matcher(value.group(1)).replaceAll("");
                if (FACTION_WORD.matcher(text).find()) {
                    offenders.add(file + ":" + lineNo + ": " + line.trim());
                }
            }
        }
        assertEquals("visible 'faction' wording left in lang files: " + offenders, 0, offenders.size());
    }
}
