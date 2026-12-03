package com.arkflame.mineclans.features;

import static org.junit.Assert.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;

public class FeatureLogicTest {
    @Test
    public void existingMessageFilesReceiveDefaultsWithoutReplacingCustomText() {
        YamlConfiguration defaults = new YamlConfiguration();
        defaults.set("features.disabled", "Default disabled");
        defaults.set("features.error", "Default error");
        YamlConfiguration existing = new YamlConfiguration();
        existing.set("features.disabled", "Custom disabled");
        existing.setDefaults(defaults);
        ConfigWrapper messages = new ConfigWrapper(null, existing);
        assertEquals("Default error", messages.getText("features.error"));
        assertEquals("Custom disabled", messages.getText("features.disabled"));
    }

    @Test
    public void warpNamesAreNormalizedAndConstrained() {
        assertEquals("north-2_a", WarpsFeature.normalize("North-2_A"));
        assertNull(WarpsFeature.normalize("a,b"));
        assertNull(WarpsFeature.normalize(""));
        assertNull(WarpsFeature.normalize("12345678901234567"));
    }

    @Test
    public void warpLocationRetainsThePlayersOrientationAndServer() {
        LocationData location = new LocationData("world", 1, 50, -3, -15, 135, "survival");
        LocationData restored = LocationUtil.parseLocationData(LocationUtil.locationDataToString(location));
        assertEquals("survival", restored.getServerName());
        assertEquals(135f, restored.getYaw(), 0f);
        assertEquals(-15f, restored.getPitch(), 0f);
    }

    @Test
    public void factionDescriptionKeepsColorsAndCountsVisibleText() {
        assertTrue(DescriptionFeature.valid("Welcome to our valley."));
        assertTrue(DescriptionFeature.valid("&#ff0000&lWelcome&r to our valley."));
        assertFalse(DescriptionFeature.valid(" "));
        assertFalse(DescriptionFeature.valid("&a&r"));
        assertTrue(DescriptionFeature.valid(new String(new char[120]).replace('\0', 'x')));
        assertFalse(DescriptionFeature.valid(new String(new char[121]).replace('\0', 'x')));
        assertTrue(DescriptionFeature.valid("&a" + new String(new char[120]).replace('\0', 'x')));
    }

    @Test
    public void leaderboardPagesAreOneBasedAndBounded() {
        assertEquals(0, LeaderboardFeature.offset("1"));
        assertEquals(10, LeaderboardFeature.offset("2"));
        assertEquals(9990, LeaderboardFeature.offset("1000"));
        assertEquals(-1, LeaderboardFeature.offset("0"));
        assertEquals(-1, LeaderboardFeature.offset("1001"));
        assertEquals(-1, LeaderboardFeature.offset("not a page"));
    }

    @Test
    public void claimFlagsFailClosedWhileLoadingAndOnlyDenySelectedActionsAfterward() {
        assertTrue(ClaimFlagsFeature.blocked(false, false));
        assertTrue(ClaimFlagsFeature.blocked(true, true));
        assertFalse(ClaimFlagsFeature.blocked(true, false));
    }
}
