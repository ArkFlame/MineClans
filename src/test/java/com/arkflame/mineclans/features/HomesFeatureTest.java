package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;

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
}
