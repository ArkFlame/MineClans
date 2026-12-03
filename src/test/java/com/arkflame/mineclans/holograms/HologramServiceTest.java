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

    @Test
    public void placesHologramAtDistanceTowardChunkCentre() {
        // Player at block (5, 5) in chunk (0, 0); centre is (8, 8), so the offset is diagonal.
        double[] target = HologramService.frontOfEye(5.0, 5.0, 0f, 5, 5, 2.5);
        double step = 2.5 / Math.sqrt(2.0);
        assertEquals(5.0 + step, target[0], 1e-9);
        assertEquals(5.0 + step, target[1], 1e-9);
    }

    @Test
    public void placementKeepsExactDistanceForNegativeChunks() {
        // Block -1 lives in chunk -1, whose centre is x = -8.
        double eyeX = -1.5;
        double eyeZ = -1.5;
        double[] target = HologramService.frontOfEye(eyeX, eyeZ, 0f, -1, -1, 2.5);
        double dx = target[0] - eyeX;
        double dz = target[1] - eyeZ;
        assertEquals(2.5, Math.sqrt(dx * dx + dz * dz), 1e-9);
        assertTrue(dx < 0 && dz < 0);
    }

    @Test
    public void standingOnChunkCentreUsesYawNotPitch() {
        // Yaw 0 faces +Z, yaw 90 faces -X (Bukkit convention).
        double[] south = HologramService.frontOfEye(8.0, 8.0, 0f, 8, 8, 2.5);
        assertEquals(8.0, south[0], 1e-9);
        assertEquals(10.5, south[1], 1e-9);
        double[] west = HologramService.frontOfEye(8.0, 8.0, 90f, 8, 8, 2.5);
        assertEquals(5.5, west[0], 1e-9);
        assertEquals(8.0, west[1], 1e-9);
    }

    private static YamlConfiguration defaults(String name) throws Exception {
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                HologramServiceTest.class.getResourceAsStream("/" + name),
                java.nio.charset.StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
