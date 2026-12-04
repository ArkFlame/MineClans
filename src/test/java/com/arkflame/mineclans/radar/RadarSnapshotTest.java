package com.arkflame.mineclans.radar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class RadarSnapshotTest {
    private static final UUID WORLD = new UUID(0L, 1L);
    private static final UUID CLAN = new UUID(0L, 2L);

    private static RadarSnapshot base() {
        return new RadarSnapshot(new UUID(0L, 9L), "steve", WORLD, 1.5, 64, -2.25, CLAN, 7L);
    }

    @Test
    public void sameStateMatchesAnUnchangedPlayer() {
        assertTrue(base().sameState("steve", WORLD, 1.5, 64, -2.25, CLAN));
    }

    @Test
    public void anyChangedFieldIsANewState() {
        RadarSnapshot snap = base();
        assertFalse("moved", snap.sameState("steve", WORLD, 1.6, 64, -2.25, CLAN));
        assertFalse("changed height", snap.sameState("steve", WORLD, 1.5, 65, -2.25, CLAN));
        assertFalse("other world", snap.sameState("steve", new UUID(0L, 3L), 1.5, 64, -2.25, CLAN));
        assertFalse("joined a clan", snap.sameState("steve", WORLD, 1.5, 64, -2.25, new UUID(0L, 4L)));
        assertFalse("left the clan", snap.sameState("steve", WORLD, 1.5, 64, -2.25, null));
        assertFalse("renamed", snap.sameState("alex", WORLD, 1.5, 64, -2.25, CLAN));
    }

    @Test
    public void noClanMatchesOnlyNoClan() {
        RadarSnapshot loner = new RadarSnapshot(new UUID(0L, 8L), "alex", WORLD, 0, 0, 0, null, 1L);
        assertTrue(loner.sameState("alex", WORLD, 0, 0, 0, null));
        assertFalse(loner.sameState("alex", WORLD, 0, 0, 0, CLAN));
    }
}
