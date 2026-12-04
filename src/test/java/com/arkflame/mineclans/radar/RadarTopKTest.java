package com.arkflame.mineclans.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class RadarTopKTest {
    private static final UUID CLAN = new UUID(1L, 1L);
    private static final UUID ALLY = new UUID(1L, 2L);
    private static final UUID OTHER = new UUID(1L, 3L);

    @Test
    public void keepsNearestFirstAndCapsAtLimit() {
        RadarTopK top = new RadarTopK();
        top.setLimit(3);
        top.clear();
        top.offer("far", RadarRules.Relation.ENEMY, 30, 0, 0);
        top.offer("near", RadarRules.Relation.MEMBER, 2, 0, 0);
        top.offer("mid", RadarRules.Relation.ALLY, 10, 0, 0);
        top.offer("worst", RadarRules.Relation.ENEMY, 40, 0, 0);
        top.offer("closest", RadarRules.Relation.ENEMY, 1, 0, 0);

        assertEquals(3, top.size());
        assertEquals("closest", top.nameAt(0));
        assertEquals("near", top.nameAt(1));
        assertEquals("mid", top.nameAt(2));
        assertEquals(RadarRules.Relation.ALLY, top.relationAt(2));
    }

    @Test
    public void tieBreaksByNameAndUsesWholeBlocks() {
        RadarTopK top = new RadarTopK();
        top.clear();
        top.offer("bob", RadarRules.Relation.ENEMY, 0, 0, 5.9);
        top.offer("alice", RadarRules.Relation.ENEMY, 0, 0, 5.9);
        assertEquals("alice", top.nameAt(0));
        assertEquals("bob", top.nameAt(1));
        assertEquals(5, top.metersAt(0));
    }

    @Test
    public void limitIsClampedToBufferCapacity() {
        RadarTopK top = new RadarTopK();
        top.setLimit(500);
        top.clear();
        for (int i = 0; i < 40; i++) {
            top.offer("p" + i, RadarRules.Relation.ENEMY, i + 1, 0, 0);
        }
        assertEquals(RadarTopK.MAX_TARGETS, top.size());
        assertEquals("p0", top.nameAt(0));

        top.setLimit(0);
        top.clear();
        top.offer("only", RadarRules.Relation.ENEMY, 1, 0, 0);
        top.offer("second", RadarRules.Relation.ENEMY, 2, 0, 0);
        assertEquals(1, top.size());
    }

    @Test
    public void prepareReportsChangesAndKeepaliveNeedsMarkSent() {
        RadarTopK top = new RadarTopK();
        top.clear();
        top.offer("a", RadarRules.Relation.MEMBER, 0, 0, 10);
        assertTrue("the first frame always differs from nothing sent", top.prepare(0f));
        top.markSent();
        assertFalse("an identical frame is skipped", top.prepare(0f));

        top.clear();
        top.offer("a", RadarRules.Relation.MEMBER, 0, 0, 9);
        assertTrue("a whole-block change is a new frame", top.prepare(0f));
        top.markSent();

        top.clear();
        top.offer("a", RadarRules.Relation.MEMBER, 0, 0, 9);
        assertTrue("a turn that changes the arrow is a new frame", top.prepare(90f));
        top.markSent();

        top.forgetSent();
        assertTrue("after forgetSent the frame is sent again", top.prepare(90f));
    }

    @Test
    public void emptyFrameDiffersFromSentFrameOnlyByContent() {
        RadarTopK top = new RadarTopK();
        top.clear();
        top.offer("a", RadarRules.Relation.ENEMY, 0, 0, 3);
        top.prepare(0f);
        top.markSent();
        top.clear();
        assertEquals(0, top.size());
        assertTrue(top.prepare(0f));
    }

    @Test
    public void arrowIndexPointsForwardForDefaultYaw() {
        // Yaw 0 faces +z, so a target straight ahead is the front arrow (index 0).
        assertEquals(0, RadarRules.arrowIndex(0f, 0, 10));
        // Facing +z, the right-hand side is -x: a target there is the right arrow (index 2).
        assertEquals(2, RadarRules.arrowIndex(0f, -10, 0));
        // The left-hand side is +x: the left arrow (index 6).
        assertEquals(6, RadarRules.arrowIndex(0f, 10, 0));
    }

    @Test
    public void considerKeepsOnlyVisibleRelationsInRadius() {
        RadarTopK top = new RadarTopK();
        top.clear();
        UUID viewer = new UUID(0L, 9L);
        UUID world = new UUID(0L, 7L);
        RadarTopK.AllyLookup allies = clan -> clan.equals(ALLY);

        RadarSnapshot member = new RadarSnapshot(new UUID(0L, 1L), "member", world, 5, 0, 0, CLAN, 1);
        RadarSnapshot ally = new RadarSnapshot(new UUID(0L, 2L), "ally", world, 0, 0, 6, ALLY, 1);
        RadarSnapshot enemy = new RadarSnapshot(new UUID(0L, 3L), "enemy", world, 0, 0, 7, OTHER, 1);
        RadarSnapshot far = new RadarSnapshot(new UUID(0L, 4L), "far", world, 500, 0, 0, CLAN, 1);
        RadarSnapshot otherWorld = new RadarSnapshot(new UUID(0L, 5L), "elsewhere", new UUID(0L, 8L), 1, 0, 0, CLAN,
                1);
        RadarSnapshot self = new RadarSnapshot(viewer, "self", world, 1, 0, 0, CLAN, 1);
        RadarSnapshot noClan = new RadarSnapshot(new UUID(0L, 6L), "loner", world, 2, 0, 0, null, 1);

        for (RadarSnapshot s : new RadarSnapshot[] {member, ally, enemy, far, otherWorld, self, noClan}) {
            RadarTopK.consider(top, s, viewer, world, 0, 0, 0, 40 * 40, CLAN, allies, true, false);
        }
        assertEquals(3, top.size());
        assertEquals("member", top.nameAt(0));
        assertEquals(RadarRules.Relation.MEMBER, top.relationAt(0));
        assertEquals("ally", top.nameAt(1));
        assertEquals(RadarRules.Relation.ALLY, top.relationAt(1));
        assertEquals("enemy", top.nameAt(2));
        assertEquals(RadarRules.Relation.ENEMY, top.relationAt(2));

        top.clear();
        RadarTopK.consider(top, enemy, viewer, world, 0, 0, 0, 40 * 40, CLAN, allies, false, false);
        assertEquals("enemies hidden when include-enemies is off", 0, top.size());
    }

    @Test
    public void bloodbathRevealsNonAlliedStrangersAsEnemies() {
        RadarTopK top = new RadarTopK();
        top.clear();
        UUID world = new UUID(0L, 7L);
        RadarSnapshot stranger = new RadarSnapshot(new UUID(0L, 3L), "stranger", world, 0, 0, 3, null, 1);
        RadarTopK.consider(top, stranger, new UUID(0L, 9L), world, 0, 0, 0, Double.MAX_VALUE, CLAN,
                clan -> false, false, true);
        assertEquals(1, top.size());
        assertEquals(RadarRules.Relation.ENEMY, top.relationAt(0));
    }
}
