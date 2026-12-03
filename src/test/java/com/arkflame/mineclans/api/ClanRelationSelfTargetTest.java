package com.arkflame.mineclans.api;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;

public class ClanRelationSelfTargetTest {

    @Test
    public void twoCacheInstancesOfOneClanCountAsSelf() {
        UUID id = UUID.randomUUID();
        Faction first = new Faction(id, UUID.randomUUID(), "alpha", "alpha");
        Faction second = new Faction(id, UUID.randomUUID(), "alpha", "alpha");
        assertTrue(ClanRelationOps.isSelfTarget(first, second));
        assertTrue(ClanRelationOps.isSelfTarget(first, first));
    }

    @Test
    public void distinctClansAndMissingHandlesAreNotSelf() {
        Faction alpha = new Faction(UUID.randomUUID(), UUID.randomUUID(), "alpha", "alpha");
        Faction beta = new Faction(UUID.randomUUID(), UUID.randomUUID(), "beta", "beta");
        assertFalse(ClanRelationOps.isSelfTarget(alpha, beta));
        assertFalse(ClanRelationOps.isSelfTarget(alpha, null));
        assertFalse(ClanRelationOps.isSelfTarget(null, null));
        Faction unidentified = new Faction("gamma");
        assertFalse(ClanRelationOps.isSelfTarget(unidentified, new Faction("gamma")));
    }
}
