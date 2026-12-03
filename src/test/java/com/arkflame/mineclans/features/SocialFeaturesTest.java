package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.services.RolesService;

public class SocialFeaturesTest {
    @Test
    public void compassFollowsMinecraftYaw() {
        assertEquals("S", MapFeature.compass(0));
        assertEquals("W", MapFeature.compass(90));
        assertEquals("N", MapFeature.compass(180));
        assertEquals("E", MapFeature.compass(270));
        assertEquals("S", MapFeature.compass(360));
        assertEquals("W", MapFeature.compass(-270));
    }

    @Test
    public void mapSizeIsOddAndBounded() {
        assertEquals(11, MapFeature.size(11));
        assertEquals(11, MapFeature.size(10));
        assertEquals(3, MapFeature.size(1));
        assertEquals(31, MapFeature.size(99));
    }

    @Test
    public void truceHasItsOwnRelationColor() {
        assertEquals(org.bukkit.ChatColor.GOLD, RelationType.TRUCE.getColor());
        assertTrue(RelationType.TRUCE.getColor() != RelationType.NEUTRAL.getColor());
    }

    @Test
    public void rolesParseCaseInsensitivelyAndRejectUnknown() {
        assertEquals(Rank.COLEADER, RolesService.parseRole("coleader"));
        assertEquals(Rank.LEADER, RolesService.parseRole("LEADER"));
        assertNull(RolesService.parseRole("owner"));
        assertFalse(RolesService.parseRole("member").isLowerThan(Rank.RECRUIT));
    }

    @Test
    public void featureMessagesExistInEveryLanguage() throws Exception {
        YamlConfiguration messages = load("messages.yml");
        YamlConfiguration english = load("lang/en.yml");
        YamlConfiguration spanish = load("lang/es.yml");
        String[] keys = {"relations.list", "roles.header", "map.header", "autoclaim.enabled",
                "extras.motd-saved", "extras.ban-done"};
        for (String key : keys) {
            assertTrue(key, messages.contains("features." + key));
            assertTrue(key, english.contains("features." + key));
            assertTrue(key, spanish.contains("features." + key));
        }
    }

    @Test
    public void catalogsShareOneKeySetAndCommandMessagesExist() throws Exception {
        YamlConfiguration messages = load("messages.yml");
        YamlConfiguration english = load("lang/en.yml");
        YamlConfiguration spanish = load("lang/es.yml");
        assertEquals(messages.getKeys(true), english.getKeys(true));
        assertEquals(english.getKeys(true), spanish.getKeys(true));
        String[] keys = {"factions.delete.usage", "factions.delete.no_permission",
                "factions.delete.success", "factions.delete.error", "factions.open.no_permission"};
        for (String key : keys) {
            assertTrue(key, messages.contains(key));
            assertTrue(key, english.contains(key));
            assertTrue(key, spanish.contains(key));
        }
    }

    private YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/" + path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
