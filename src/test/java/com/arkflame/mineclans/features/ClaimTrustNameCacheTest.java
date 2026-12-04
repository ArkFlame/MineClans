package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

public class ClaimTrustNameCacheTest {

    @Test
    public void rememberedNamesNeverGrowPastTheCap() {
        Map<UUID, String> names = new HashMap<>();
        for (int i = 0; i < ClaimTrustFeature.MAX_REMEMBERED_NAMES * 3; i++) {
            ClaimTrustFeature.remember(names, UUID.randomUUID(), "p" + i);
            assertTrue(names.size() <= ClaimTrustFeature.MAX_REMEMBERED_NAMES);
        }
    }

    @Test
    public void aFullMapIsClearedBeforeANewUuidGoesIn() {
        Map<UUID, String> names = new HashMap<>();
        for (int i = 0; i < ClaimTrustFeature.MAX_REMEMBERED_NAMES; i++) {
            names.put(UUID.randomUUID(), "old" + i);
        }
        UUID fresh = UUID.randomUUID();
        ClaimTrustFeature.remember(names, fresh, "fresh");
        assertEquals(1, names.size());
        assertEquals("fresh", names.get(fresh));
    }

    @Test
    public void overwritingAKnownUuidAtTheCapKeepsTheOtherNames() {
        Map<UUID, String> names = new HashMap<>();
        UUID known = UUID.randomUUID();
        names.put(known, "Old");
        for (int i = 1; i < ClaimTrustFeature.MAX_REMEMBERED_NAMES; i++) {
            names.put(UUID.randomUUID(), "p" + i);
        }
        ClaimTrustFeature.remember(names, known, "New");
        assertEquals(ClaimTrustFeature.MAX_REMEMBERED_NAMES, names.size());
        assertEquals("New", names.get(known));
    }
}
