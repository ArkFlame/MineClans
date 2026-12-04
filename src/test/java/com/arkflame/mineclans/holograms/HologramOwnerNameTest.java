package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

/**
 * The hologram owner line must come from the clan player cache, never from a Bukkit offline lookup on the viewer's
 * thread. These tests pin the non-Bukkit path: a cached name is returned, and an uncached owner returns null so the
 * caller shows its label.
 */
public class HologramOwnerNameTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000aa01");

    private static Faction clan() {
        return new Faction(UUID.fromString("00000000-0000-0000-0000-00000000cc01"), OWNER, "clan", "Clan");
    }

    @Test
    public void ownerNameComesFromTheSuppliedLookup() {
        assertEquals("Alice", clan().getOwnerName(id -> OWNER.equals(id) ? "Alice" : null));
    }

    @Test
    public void uncachedOwnerIsNullSoTheCallerShowsItsLabel() {
        assertNull(clan().getOwnerName(id -> null));
    }
}
