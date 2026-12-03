package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class HologramServiceTest {
    @Test
    public void formatsEveryLineAndReplacesAllStats() {
        assertEquals(Arrays.asList("§6Knights", "§eMembers: 5 Power: -2", "Claims: 7"),
                HologramService.format(Arrays.asList("&6{faction}", "&eMembers: {members} Power: {power}",
                        "Claims: {claims}"), "Knights", 5, "-2", 7));
    }

    @Test
    public void onlyAcceptsAirMaterialsAcrossBukkitVersions() {
        assertTrue(HologramService.isAir("AIR"));
        assertTrue(HologramService.isAir("CAVE_AIR"));
        assertTrue(HologramService.isAir("VOID_AIR"));
        assertFalse(HologramService.isAir("WATER"));
        assertFalse(HologramService.isAir("TALL_GRASS"));
    }

    @Test
    public void disabledToggleTurnsOffTheBackendAndClaimEnterDisplay() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");
        config.set("enabled", false);
        config.set("show-on-claim-enter", true);

        HologramService.Display display = HologramService.parse(config);

        assertFalse(display.enabled);
        assertFalse(display.showOnClaimEnter);
        assertTrue(display.templates.isEmpty());
    }

    @Test
    public void enabledToggleKeepsConfiguredLinesAndClampsBadNumbers() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");
        config.set("distance", -4.0);
        config.set("duration-ticks", 0);

        HologramService.Display display = HologramService.parse(config);

        assertTrue(display.enabled);
        assertEquals(2.0, display.distance, 0);
        assertEquals(1, display.durationTicks);
        assertEquals(4, display.templates.size());
    }

    private static YamlConfiguration defaults(String name) throws Exception {
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                HologramServiceTest.class.getResourceAsStream("/" + name),
                java.nio.charset.StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
