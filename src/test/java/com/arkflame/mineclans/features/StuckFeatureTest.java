package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.bukkit.Material;
import org.junit.Test;

/** Pure rules behind {@code /f stuck}. */
public class StuckFeatureTest {

    @Test
    public void openAirAboveSolidGroundIsSafe() {
        assertTrue(StuckFeature.isSafe(Material.AIR, Material.AIR, Material.STONE));
        assertTrue(StuckFeature.isSafe(Material.AIR, Material.AIR, Material.GRASS_BLOCK));
    }

    @Test
    public void spotWithoutFloorOrWithBlockedHeadIsRejected() {
        assertFalse("nothing underfoot", StuckFeature.isSafe(Material.AIR, Material.AIR, Material.AIR));
        assertFalse("head is inside a wall", StuckFeature.isSafe(Material.AIR, Material.STONE, Material.STONE));
        assertFalse("feet are inside a wall", StuckFeature.isSafe(Material.STONE, Material.AIR, Material.STONE));
    }

    @Test
    public void hazardsAreNeverChosenAsFloorOrSpace() {
        assertFalse("lava in the feet space", StuckFeature.isSafe(Material.LAVA, Material.AIR, Material.STONE));
        assertFalse("water in the head space", StuckFeature.isSafe(Material.AIR, Material.WATER, Material.STONE));
        assertFalse("cactus as floor", StuckFeature.isSafe(Material.AIR, Material.AIR, Material.CACTUS));
        assertFalse("lava as floor", StuckFeature.isSafe(Material.AIR, Material.AIR, Material.LAVA));
    }

    @Test
    public void searchBoundsAreSmallAndBounded() {
        assertEquals(8, StuckFeature.DEFAULT_RADIUS);
        assertEquals(16, StuckFeature.MAX_RADIUS);
        assertTrue(StuckFeature.VERTICAL_REACH <= 16);
    }

    @Test
    public void stuckConfigIsShippedWithTheToggle() throws IOException {
        String text = new String(Files.readAllBytes(Paths.get("src/main/resources/stuck.yml")), StandardCharsets.UTF_8);
        assertTrue(text.contains("enabled: true"));
        assertTrue(text.contains("cooldown-seconds: 300"));
        assertTrue(text.contains("radius: 8"));
    }

}
