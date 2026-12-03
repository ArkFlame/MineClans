package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.hooks.FactionPlaceholders.PlaceholderFacts;
import com.arkflame.mineclans.hooks.FactionPlaceholders.RelationalFacts;
import com.arkflame.mineclans.services.UpgradeType;

/**
 * Characterizes the %factions_*% and %rel_factions_*% name table. Every documented key in
 * placeholders.txt must resolve; unknown names must resolve to null.
 */
public class FactionPlaceholdersTest {

    /** Every PlaceholderFacts method answers "v:&lt;method&gt;[:arg]", so routing is visible in the output. */
    private static PlaceholderFacts echoFacts() {
        return (PlaceholderFacts) Proxy.newProxyInstance(
                FactionPlaceholdersTest.class.getClassLoader(),
                new Class<?>[] {PlaceholderFacts.class},
                (proxy, method, args) -> {
                    StringBuilder out = new StringBuilder("v:").append(method.getName());
                    if (args != null && args.length > 0) {
                        out.append(':').append(args[0]);
                    }
                    return out.toString();
                });
    }

    private static RelationalFacts echoRelational() {
        return new RelationalFacts() {
            @Override
            public String prefix() {
                return "rel-prefix";
            }

            @Override
            public String color() {
                return "rel-color";
            }
        };
    }

    /** Reads placeholders.txt and returns the identifiers after "factions_" or "rel_factions_". */
    private static List<String> documented(String prefix) throws IOException {
        List<String> keys = new ArrayList<>();
        for (String line : Files.readAllLines(new File("placeholders.txt").toPath(), StandardCharsets.UTF_8)) {
            String key = line.trim();
            if (!key.startsWith("%" + prefix) || !key.endsWith("%")) {
                continue;
            }
            key = key.substring(1, key.length() - 1);
            key = key.substring(prefix.length());
            keys.add(key.replace("<id>", "sample").replace("<n>", "1"));
        }
        return keys;
    }

    @Test
    public void everyDocumentedFactionKeyResolves() throws IOException {
        List<String> keys = documented("factions_");
        assertTrue("placeholders.txt must document faction keys", keys.size() >= 30);
        for (String key : keys) {
            String value = FactionPlaceholders.resolve(key, echoFacts());
            assertNotNull("documented key did not resolve: " + key, value);
            assertFalse("documented key resolved empty: " + key, value.isEmpty());
        }
    }

    @Test
    public void everyDocumentedRelationalKeyResolves() throws IOException {
        List<String> keys = documented("rel_factions_");
        assertEquals(2, keys.size());
        for (String key : keys) {
            assertNotNull("documented relational key did not resolve: " + key,
                    FactionPlaceholders.resolveRelational(key, echoRelational()));
        }
    }

    @Test
    public void unknownNamesResolveToNull() {
        String[] unknown = {"", "nope", "name_extra", "event", "upgrade_", "upgrade_nope", "upgrade_points_x",
            "relations", "quest", "leaderboards"};
        for (String key : unknown) {
            assertNull(key, FactionPlaceholders.resolve(key, echoFacts()));
        }
        assertNull(FactionPlaceholders.resolveRelational("nope", echoRelational()));
        assertNull(FactionPlaceholders.resolveRelational("", echoRelational()));
    }

    @Test
    public void aliasesRouteToTheSameSource() {
        PlaceholderFacts facts = echoFacts();
        assertEquals("v:maxPower", FactionPlaceholders.resolve("power_max", facts));
        assertEquals("v:maxPower", FactionPlaceholders.resolve("max_power", facts));
        assertEquals("v:homesSlots", FactionPlaceholders.resolve("homes_slots", facts));
        assertEquals("v:bankLogEntries", FactionPlaceholders.resolve("banklog_entries", facts));
        assertEquals("v:focusOnline", FactionPlaceholders.resolve("focus_online", facts));
        assertEquals("v:eventTimeLeft", FactionPlaceholders.resolve("event_time_left", facts));
    }

    @Test
    public void parameterisedKeysPassTheSuffixThrough() {
        PlaceholderFacts facts = echoFacts();
        assertEquals("v:questProgress:daily", FactionPlaceholders.resolve("quest_progress_daily", facts));
        assertEquals("v:questTarget:daily", FactionPlaceholders.resolve("quest_target_daily", facts));
        assertEquals("v:leaderboard:3", FactionPlaceholders.resolve("leaderboard_3", facts));
    }

    @Test
    public void upgradeKeysAreCaseInsensitiveAndCoverEveryType() {
        for (UpgradeType type : UpgradeType.values()) {
            String resolved = FactionPlaceholders.resolve("upgrade_" + type.key(), echoFacts());
            assertEquals("v:upgradeLevel:" + type, resolved);
        }
        assertEquals("v:upgradeLevel:" + UpgradeType.HOME_SLOTS,
                FactionPlaceholders.resolve("upgrade_HOME_SLOTS", echoFacts()));
        assertEquals("v:upgradePoints", FactionPlaceholders.resolve("upgrade_points", echoFacts()));
    }

    @Test
    public void notYetLoadedValuesResolveToEmpty() {
        PlaceholderFacts empty = (PlaceholderFacts) Proxy.newProxyInstance(
                FactionPlaceholdersTest.class.getClassLoader(),
                new Class<?>[] {PlaceholderFacts.class},
                (proxy, method, args) -> null);
        assertEquals("", FactionPlaceholders.resolve("name", empty));
        assertEquals("", FactionPlaceholders.resolve("warps", empty));
        assertEquals("", FactionPlaceholders.resolve("quest_progress_daily", empty));
        assertEquals("", FactionPlaceholders.resolve("leaderboard_2", empty));
        assertEquals("", FactionPlaceholders.resolve("upgrade_power_cap", empty));
        assertEquals("", FactionPlaceholders.resolveRelational("prefix", new RelationalFacts() {
            @Override
            public String prefix() {
                return null;
            }

            @Override
            public String color() {
                return null;
            }
        }));
    }

    @Test
    public void badLeaderboardPositionIsEmptyNotUnknown() {
        assertEquals("", FactionPlaceholders.resolve("leaderboard_x", echoFacts()));
    }
}
