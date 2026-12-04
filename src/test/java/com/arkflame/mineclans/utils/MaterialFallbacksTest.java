package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class MaterialFallbacksTest {

    /** Stands in for Material.matchMaterial on a server that knows only the 1.8 to 1.11 names. */
    private static String legacyServer(String name) {
        Set<String> known = new HashSet<>(Arrays.asList("BED", "STONE", "SUGAR", "CHEST"));
        return known.contains(name) ? name : null;
    }

    @Test
    public void modernNameWinsWhenTheServerKnowsIt() {
        assertEquals("STONE", MaterialFallbacks.lookup("stone", name -> name.equals("STONE") ? "STONE" : null));
    }

    @Test
    public void redBedFallsBackToBedOnLegacyServers() {
        assertEquals("BED", MaterialFallbacks.lookup("RED_BED", MaterialFallbacksTest::legacyServer));
        assertEquals("BED", MaterialFallbacks.lookup(" red_bed ", MaterialFallbacksTest::legacyServer));
    }

    @Test
    public void unknownNamesStayNullAndNullDoesNotThrow() {
        assertNull(MaterialFallbacks.lookup("NOT_A_MATERIAL", MaterialFallbacksTest::legacyServer));
        assertNull(MaterialFallbacks.lookup(null, MaterialFallbacksTest::legacyServer));
        assertNull(MaterialFallbacks.lookup("null", MaterialFallbacksTest::legacyServer));
    }

    @Test
    public void fallbackForReturnsLegacyNameOnlyForKnownModernNames() {
        assertEquals("BED", MaterialFallbacks.fallbackFor("RED_BED"));
        assertNull(MaterialFallbacks.fallbackFor("STONE"));
    }
}
