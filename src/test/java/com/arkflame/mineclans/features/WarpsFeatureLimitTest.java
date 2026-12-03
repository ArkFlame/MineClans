package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/** Boundary checks for the warp limit: the fifteenth warp fits, the seventeenth does not, and overwrites are free. */
public class WarpsFeatureLimitTest {

    @Test
    public void limitIsSixteenWarps() {
        assertEquals(16, WarpsFeature.MAX_WARPS);
    }

    @Test
    public void newWarpFitsBelowTheLimit() {
        assertTrue(WarpsFeature.mayStore(0, false));
        assertTrue(WarpsFeature.mayStore(15, false));
    }

    @Test
    public void newWarpIsRefusedAtTheLimit() {
        assertFalse(WarpsFeature.mayStore(16, false));
        assertFalse(WarpsFeature.mayStore(17, false));
    }

    @Test
    public void overwritingAnExistingWarpIsAllowedAtTheLimit() {
        assertTrue(WarpsFeature.mayStore(16, true));
    }

    @Test
    public void limitMessageAgreesWithTheConstant() throws Exception {
        YamlConfiguration messages;
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)) {
            messages = YamlConfiguration.loadConfiguration(reader);
        }
        // The catalog text says "16 warps"; if the constant changes, the message has to change too.
        assertTrue(messages.getString("features.warps.limit").contains(String.valueOf(WarpsFeature.MAX_WARPS)));
    }
}
