package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.UUID;

import org.junit.Test;

public class HomesFeatureTest {
    @Test
    public void slotsAreBasePlusUpgradeClamped() {
        assertEquals(1, HomesFeature.totalSlots(0, 0, 7));
        assertEquals(4, HomesFeature.totalSlots(1, 3, 7));
        assertEquals(7, HomesFeature.totalSlots(5, 50, 20));
        assertEquals(3, HomesFeature.totalSlots(1, 5, 3));
    }

    @Test
    public void namesAndAutoNames() {
        assertEquals("base", HomesFeature.normalize("Base"));
        assertNull(HomesFeature.normalize("bad name"));
        assertNull(HomesFeature.normalize(null));
        assertEquals("home2", HomesFeature.nextName(Arrays.asList("home1", "x")));
    }

    @Test
    public void teleportCooldownCountsDownPerPlayer() {
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertEquals(0L, HomesFeature.cooldownRemainingMillis(player, 1_000L));
        HomesFeature.startCooldown(player, 30);
        long remaining = HomesFeature.cooldownRemainingMillis(player, System.currentTimeMillis());
        assertTrue(remaining > 29_000L && remaining <= 30_000L);
        assertEquals(0L, HomesFeature.cooldownRemainingMillis(other, System.currentTimeMillis()));
        assertEquals(0L, HomesFeature.cooldownRemainingMillis(player, Long.MAX_VALUE / 2));
    }
}
