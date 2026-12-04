package com.arkflame.mineclans.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.radar.RadarRules.Relation;
import com.arkflame.mineclans.radar.RadarRules.Target;

public class RadarRulesTest {

    @Test
    public void classifyByClanRelation() {
        assertEquals(Relation.MEMBER, RadarRules.classify("red", "red", false, false));
        assertEquals(Relation.ALLY, RadarRules.classify("red", "blue", true, false));
        assertEquals(Relation.ENEMY, RadarRules.classify("red", "blue", false, true));
        assertEquals(Relation.IGNORE, RadarRules.classify("red", "blue", false, false));
        assertEquals(Relation.IGNORE, RadarRules.classify(null, "blue", false, true));
        assertEquals(Relation.IGNORE, RadarRules.classify("red", null, false, true));
    }

    @Test
    public void rangeIsInclusiveAndSquared() {
        assertTrue(RadarRules.inRadius(10, 0, 0, 10));
        assertTrue(RadarRules.inRadius(6, 0, 8, 10));
        assertFalse(RadarRules.inRadius(6, 1, 8, 10));
        assertFalse(RadarRules.inRadius(0, 0, 0, 0));
    }

    @Test
    public void nearestDropsIgnoredSortsAndCaps() {
        List<Target> in = new ArrayList<>();
        in.add(new Target("far", Relation.ENEMY, 900));
        in.add(new Target("ignored", Relation.IGNORE, 1));
        in.add(new Target("bob", Relation.MEMBER, 25));
        in.add(new Target("ann", Relation.ALLY, 25));
        in.add(new Target("near", Relation.ENEMY, 4));
        List<Target> out = RadarRules.nearest(in, 3);
        assertEquals(3, out.size());
        assertEquals("near", out.get(0).name);
        assertEquals("ann", out.get(1).name);
        assertEquals("bob", out.get(2).name);
    }

    @Test
    public void arrowsFollowViewerYaw() {
        // Yaw 0 faces +z: straight ahead is up, the viewer's right side is -x.
        assertEquals("▲", RadarRules.arrowFor(0f, 0, 10));
        assertEquals("►", RadarRules.arrowFor(0f, -10, 0));
        assertEquals("◄", RadarRules.arrowFor(0f, 10, 0));
        assertEquals("▼", RadarRules.arrowFor(0f, 0, -10));
        // Yaw 90 faces -x (forward = (-sin, cos) = (-1, 0)), so a target at -x is straight ahead.
        assertEquals("▲", RadarRules.arrowFor(90f, -10, 0));
        assertEquals("▼", RadarRules.arrowFor(-90f, -10, 0));
        // Unnormalised yaw (350 degrees) behaves like 350 - 360 = -10.
        assertEquals("▲", RadarRules.arrowFor(350f, 0, 10));
    }

    @Test
    public void wrapDegreesRange() {
        assertEquals(10.0, RadarRules.wrapDegrees(370.0), 1e-9);
        assertEquals(-170.0, RadarRules.wrapDegrees(190.0), 1e-9);
        assertEquals(-180.0, RadarRules.wrapDegrees(180.0), 1e-9);
    }
}
