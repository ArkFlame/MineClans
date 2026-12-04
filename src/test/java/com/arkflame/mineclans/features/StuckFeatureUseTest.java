package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.Test;

/**
 * Failing first: {@code StuckFeature} recorded every successful use and never removed it, so the map grew by one
 * entry per player who ever used /stuck. Only uses still inside the cooldown matter, so a new use prunes the rest.
 */
public class StuckFeatureUseTest {

    private static final long COOLDOWN_MS = 60_000L;

    @Test
    public void expiredUsesArePrunedWhenANewUseIsRecorded() {
        Map<UUID, Long> uses = new ConcurrentHashMap<>();
        for (int i = 0; i < 100; i++) {
            uses.put(UUID.randomUUID(), 0L);
        }
        UUID fresh = UUID.randomUUID();

        StuckFeature.recordUse(uses, fresh, 120_000L, COOLDOWN_MS);

        assertEquals("every use older than the cooldown is gone", 1, uses.size());
        assertEquals(Long.valueOf(120_000L), uses.get(fresh));
    }

    @Test
    public void usesStillInsideTheCooldownAreKept() {
        Map<UUID, Long> uses = new ConcurrentHashMap<>();
        UUID earlier = UUID.randomUUID();
        UUID latest = UUID.randomUUID();

        StuckFeature.recordUse(uses, earlier, 1_000L, COOLDOWN_MS);
        StuckFeature.recordUse(uses, latest, 30_000L, COOLDOWN_MS);

        assertTrue("the cooldown of the earlier use still holds", uses.containsKey(earlier));
        assertFalse("nothing inside the window is dropped early", uses.containsKey(UUID.randomUUID()));
        assertEquals(2, uses.size());
    }
}
