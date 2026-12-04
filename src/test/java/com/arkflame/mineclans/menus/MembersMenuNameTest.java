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

    @Test
    public void onlineMemberOwnsTheSkull() {
        assertEquals(MembersMenu.OwnerSource.ONLINE, MembersMenu.ownerSource(true, null));
        assertEquals(MembersMenu.OwnerSource.ONLINE, MembersMenu.ownerSource(true, "Cached"));
    }

    @Test
    public void offlineMemberUsesOnlyACachedName() {
        assertEquals(MembersMenu.OwnerSource.CACHED_NAME, MembersMenu.ownerSource(false, "Cached"));
    }

    @Test
    public void uncachedOfflineMemberKeepsAPlainSkull() {
        assertEquals(MembersMenu.OwnerSource.NONE, MembersMenu.ownerSource(false, null));
        assertEquals(MembersMenu.OwnerSource.NONE, MembersMenu.ownerSource(false, ""));
    }
}
