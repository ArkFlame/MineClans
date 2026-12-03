package com.arkflame.mineclans.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class FactionPlayerClaimTest {

    @Test
    public void claimAssignsClanToFactionlessProfile() {
        FactionPlayer player = new FactionPlayer(UUID.randomUUID());
        UUID clan = UUID.randomUUID();

        assertTrue(player.claimFactionIfUnset(clan));
        assertEquals(clan, player.getFactionIdRaw());
    }

    @Test
    public void claimDoesNotOverwriteExistingClan() {
        FactionPlayer player = new FactionPlayer(UUID.randomUUID());
        UUID existing = UUID.randomUUID();
        player.setFactionId(existing);

        assertFalse(player.claimFactionIfUnset(UUID.randomUUID()));
        assertEquals(existing, player.getFactionIdRaw());
    }

    @Test
    public void claimRejectsNullClan() {
        FactionPlayer player = new FactionPlayer(UUID.randomUUID());

        assertFalse(player.claimFactionIfUnset(null));
        assertEquals(null, player.getFactionIdRaw());
    }
}
