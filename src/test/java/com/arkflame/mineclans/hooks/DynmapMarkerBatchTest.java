package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.UUID;
import com.arkflame.mineclans.enums.RelationType;
import org.junit.Test;

public class DynmapMarkerBatchTest {
    private static final UUID FACTION = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    public void aBurstOfChangesToOneMarkerSchedulesOneFlushAndOneEntry() {
        DynmapMarkerBatch batch = new DynmapMarkerBatch();
        int scheduled = 0;
        for (int i = 0; i < 100; i++) {
            if (batch.add("faction_1_2_world", DynmapMarkerBatch.Change.claim(1, 2, "world", FACTION))) {
                scheduled++;
            }
        }
        assertEquals("only the first change asks for a flush", 1, scheduled);
        assertEquals(1, batch.size());
        Map<String, DynmapMarkerBatch.Change> drained = batch.drain();
        assertEquals(1, drained.size());
        assertEquals(FACTION, drained.get("faction_1_2_world").factionId);
        assertEquals(0, batch.size());
    }

    @Test
    public void nextChangeAfterDrainSchedulesAgain() {
        DynmapMarkerBatch batch = new DynmapMarkerBatch();
        assertTrue(batch.add("a", DynmapMarkerBatch.Change.removal(0, 0, "w")));
        assertFalse(batch.add("b", DynmapMarkerBatch.Change.removal(1, 0, "w")));
        batch.drain();
        assertTrue(batch.add("a", DynmapMarkerBatch.Change.removal(0, 0, "w")));
    }

    @Test
    public void claimThenRemovalLeavesRemovalSoTheMarkerIsDeleted() {
        DynmapMarkerBatch.Change merged = DynmapMarkerBatch.Change.merge(
                DynmapMarkerBatch.Change.claim(1, 2, "w", FACTION), DynmapMarkerBatch.Change.removal(1, 2, "w"));
        assertTrue(merged.remove);
    }

    @Test
    public void removalThenClaimRecreatesTheMarkerWithTheNewOwner() {
        DynmapMarkerBatch.Change merged = DynmapMarkerBatch.Change.merge(
                DynmapMarkerBatch.Change.removal(1, 2, "w"), DynmapMarkerBatch.Change.claim(1, 2, "w", OTHER));
        assertFalse(merged.remove);
        assertEquals(OTHER, merged.factionId);
    }

    @Test
    public void styleAfterClaimKeepsTheOwnerAndAppliesTheRelation() {
        DynmapMarkerBatch.Change merged = DynmapMarkerBatch.Change.merge(
                DynmapMarkerBatch.Change.claim(1, 2, "w", FACTION),
                DynmapMarkerBatch.Change.style(1, 2, "w", RelationType.ENEMY));
        assertFalse(merged.remove);
        assertEquals(FACTION, merged.factionId);
        assertEquals(RelationType.ENEMY, merged.relation);
    }

    @Test
    public void styleAfterRemovalStaysRemoved() {
        DynmapMarkerBatch.Change merged = DynmapMarkerBatch.Change.merge(
                DynmapMarkerBatch.Change.removal(1, 2, "w"),
                DynmapMarkerBatch.Change.style(1, 2, "w", RelationType.ALLY));
        assertTrue(merged.remove);
        assertNull(merged.factionId);
    }

    @Test
    public void clearDropsPendingChangesAndAllowsANewSchedule() {
        DynmapMarkerBatch batch = new DynmapMarkerBatch();
        assertTrue(batch.add("a", DynmapMarkerBatch.Change.removal(0, 0, "w")));
        batch.clear();
        assertEquals(0, batch.size());
        assertTrue(batch.add("a", DynmapMarkerBatch.Change.removal(0, 0, "w")));
    }
}
