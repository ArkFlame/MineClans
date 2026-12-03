package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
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
}
