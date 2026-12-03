package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.utils.DurationFormat;

public class TagAndPlaytimeTest {

    @Test
    public void sessionSecondsNeverGoNegative() {
        assertEquals(0L, DurationFormat.wholeSeconds(-5_000L));
        assertEquals(0L, DurationFormat.wholeSeconds(999L));
        assertEquals(1L, DurationFormat.wholeSeconds(1_999L));
        assertEquals(300L, DurationFormat.wholeSeconds(300_000L));
    }

    @Test
    public void playtimeFormatsTheLargestUnitsFirst() {
        assertEquals("45s", DurationFormat.localized(45L, "d", "h", "m", "s"));
        assertEquals("2m", DurationFormat.localized(120L, "d", "h", "m", "s"));
        assertEquals("1h 2m", DurationFormat.localized(3_725L, "d", "h", "m", "s"));
        assertEquals("1d 1h 1m", DurationFormat.localized(90_061L, "d", "h", "m", "s"));
        assertEquals("0s", DurationFormat.localized(-10L, "d", "h", "m", "s"));
    }

    @Test
    public void tagAndPlaytimeMessagesExistInEveryCatalog() throws Exception {
        YamlConfiguration messages = load("messages.yml");
        YamlConfiguration english = load("lang/en.yml");
        YamlConfiguration spanish = load("lang/es.yml");
        String[] keys = {"tag.no-permission", "tag.leader-only", "tag.none", "tag.current", "tag.usage",
                "tag.saved", "tag.cleared", "tag.taken", "tag.too-short", "tag.too-long",
                "tag.bad-characters", "tag.blacklisted", "playtime.no-permission", "playtime.not-member",
                "playtime.line", "playtime.unit-day", "playtime.unit-hour", "playtime.unit-minute",
                "playtime.unit-second"};
        for (String key : keys) {
            assertTrue(key, messages.contains("features." + key));
            assertTrue(key, english.contains("features." + key));
            assertTrue(key, spanish.contains("features." + key));
        }
    }

    @Test
    public void tagAndPlaytimeDefaultsAreShippedAsDocumented() throws Exception {
        YamlConfiguration tag = load("tag.yml");
        assertTrue(tag.getBoolean("enabled"));
        assertEquals(2, tag.getInt("min-length"));
        assertEquals(5, tag.getInt("max-length"));
        YamlConfiguration playtime = load("playtime.yml");
        assertTrue(playtime.getBoolean("enabled"));
        assertEquals(5, playtime.getInt("flush-minutes"));
        assertEquals("%factions_tag%", load("chat.yml").getConfigurationSection("global").getString("clan-tag"));
    }

    @Test
    public void tagPermissionsAreDeclaredInPluginYml() throws Exception {
        YamlConfiguration plugin = load("plugin.yml");
        assertTrue(plugin.contains("permissions.mineclans.tag"));
        assertTrue(plugin.contains("permissions.mineclans.playtime"));
    }

    private YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/" + path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
