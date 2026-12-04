package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

public class MembersMenuNameTest {
    private static final UUID ID = UUID.fromString("12345678-1234-1234-1234-123456789abc");

    @Test
    public void liveNameWinsOverCachedRecord() {
        assertEquals("Live", MembersMenu.displayName("Live", "Cached", ID));
    }

    @Test
    public void cachedRecordIsUsedWhenThePlayerIsOffline() {
        assertEquals("Cached", MembersMenu.displayName(null, "Cached", ID));
    }

    @Test
    public void uncachedUuidFallsBackToItsPrefixWithoutBukkitLookup() {
        assertEquals("12345678", MembersMenu.displayName(null, null, ID));
    }
}
