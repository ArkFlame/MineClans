package com.arkflame.mineclans.api;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

public class ClanLifecycleOpsRenameTest {
    /** A name lookup that finds the renaming clan itself (a change of case) is not a collision. */
    @Test
    public void theRenamingClanHoldingItsOwnNameIsNotACollision() {
        Faction self = new Faction(UUID.randomUUID());
        assertFalse(ClanLifecycleOps.collidesWithAnotherClan(self, self));
        assertFalse(ClanLifecycleOps.collidesWithAnotherClan(new Faction(self.getId()), self));
    }

    @Test
    public void anotherClanHoldingTheNameIsACollisionInAnyCase() {
        Faction renaming = new Faction(UUID.randomUUID());
        Faction other = new Faction(UUID.randomUUID());
        assertTrue(ClanLifecycleOps.collidesWithAnotherClan(other, renaming));
        assertTrue("a player without a clan cannot take a name that is held",
                ClanLifecycleOps.collidesWithAnotherClan(other, null));
    }

    @Test
    public void aFreeNameIsNeverACollision() {
        assertFalse(ClanLifecycleOps.collidesWithAnotherClan(null, new Faction(UUID.randomUUID())));
        assertFalse(ClanLifecycleOps.collidesWithAnotherClan(null, null));
    }
}
