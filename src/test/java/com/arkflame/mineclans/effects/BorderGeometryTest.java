package com.arkflame.mineclans.effects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class BorderGeometryTest {
    @Test
    public void clampsSpacingIntoRepresentableRange() {
        assertEquals(1.0, BorderGeometry.clampSpacing(0.25), 0);
        assertEquals(16.0, BorderGeometry.clampSpacing(99.0), 0);
        assertEquals(4.0, BorderGeometry.clampSpacing(Double.NaN), 0);
        assertEquals(4.0, BorderGeometry.clampSpacing(Double.POSITIVE_INFINITY), 0);
        assertEquals(4.0, BorderGeometry.clampSpacing(4.0), 0);
    }

    @Test
    public void stepsFollowSpacingAndStayPositive() {
        assertEquals(4, BorderGeometry.steps(4.0));
        assertEquals(16, BorderGeometry.steps(1.0));
        assertEquals(1, BorderGeometry.steps(16.0));
        assertEquals(1, BorderGeometry.steps(99.0));
        assertEquals(16, BorderGeometry.steps(0.1));
    }

    @Test
    public void sideIncludesBothEndsInOrder() {
        List<BorderGeometry.Point> north = BorderGeometry.side(0, 0, BorderGeometry.Side.NORTH, 4.0);
        assertEquals(5, north.size());
        assertEquals(new BorderGeometry.Point(0, 0), north.get(0));
        assertEquals(new BorderGeometry.Point(16, 0), north.get(4));
        List<BorderGeometry.Point> east = BorderGeometry.side(0, 0, BorderGeometry.Side.EAST, 4.0);
        assertEquals(new BorderGeometry.Point(16, 0), east.get(0));
        assertEquals(new BorderGeometry.Point(16, 16), east.get(4));
        List<BorderGeometry.Point> south = BorderGeometry.side(0, 0, BorderGeometry.Side.SOUTH, 4.0);
        assertEquals(new BorderGeometry.Point(16, 16), south.get(0));
        assertEquals(new BorderGeometry.Point(0, 16), south.get(4));
        List<BorderGeometry.Point> west = BorderGeometry.side(0, 0, BorderGeometry.Side.WEST, 4.0);
        assertEquals(new BorderGeometry.Point(0, 16), west.get(0));
        assertEquals(new BorderGeometry.Point(0, 0), west.get(4));
    }

    @Test
    public void sideRespectsChunkOffset() {
        List<BorderGeometry.Point> north = BorderGeometry.side(-2, 3, BorderGeometry.Side.NORTH, 16.0);
        assertEquals(new BorderGeometry.Point(-32, 48), north.get(0));
        assertEquals(new BorderGeometry.Point(-16, 48), north.get(1));
    }

    @Test
    public void perimeterHasNoDuplicateCorners() {
        List<BorderGeometry.Point> points = BorderGeometry.perimeter(0, 0, 4.0);
        assertEquals(16, points.size());
        Set<BorderGeometry.Point> unique = new HashSet<>(points);
        assertEquals(points.size(), unique.size());
        assertTrue(unique.contains(new BorderGeometry.Point(0, 0)));
        assertTrue(unique.contains(new BorderGeometry.Point(16, 0)));
        assertTrue(unique.contains(new BorderGeometry.Point(16, 16)));
        assertTrue(unique.contains(new BorderGeometry.Point(0, 16)));
    }

    @Test
    public void borderOnlyGeneratesExposedSides() {
        List<BorderGeometry.Point> points = BorderGeometry.border(0, 0, 4.0, true, false, true, false);
        assertEquals(8, points.size());
        Set<BorderGeometry.Point> unique = new HashSet<>(points);
        assertEquals(points.size(), unique.size());
        for (BorderGeometry.Point point : points) {
            assertTrue(point.z == 0 || point.z == 16);
        }
    }

    @Test
    public void borderWithNoExposedSideIsEmpty() {
        assertTrue(BorderGeometry.border(0, 0, 4.0, false, false, false, false).isEmpty());
    }

    @Test
    public void chunkKeyCombinesWorldAndCoordinates() {
        assertEquals("world:1:-2", BorderGeometry.chunkKey("world", 1, -2));
        assertTrue(BorderGeometry.needsRefresh(null, "world:0:0"));
        assertFalse(BorderGeometry.needsRefresh("world:0:0", "world:0:0"));
        assertFalse(BorderGeometry.needsRefresh("world:0:0", null));
    }

    @Test
    public void throttlesRedrawsUntilIntervalElapsed() {
        assertFalse(BorderGeometry.needsRefresh("a", "a", 0L, 1000L, 500L));
        assertFalse(BorderGeometry.needsRefresh("a", "b", 900L, 1000L, 500L));
        assertTrue(BorderGeometry.needsRefresh("a", "b", 400L, 1000L, 500L));
        assertTrue(BorderGeometry.needsRefresh("a", "b", 0L, 1L, 0L));
    }

    @Test
    public void activeWindowHandlesToggleAndExpiry() {
        assertTrue(BorderGeometry.active(true, 0L, 500L));
        assertFalse(BorderGeometry.active(false, 500L, 500L));
        assertTrue(BorderGeometry.active(false, 501L, 500L));
    }

    @Test
    public void radiusIsInclusiveAndNeverNegative() {
        assertTrue(BorderGeometry.withinRadius(0, 0, 2, -2, 2));
        assertFalse(BorderGeometry.withinRadius(0, 0, 3, 0, 2));
        assertTrue(BorderGeometry.withinRadius(5, 5, 5, 5, 0));
        assertFalse(BorderGeometry.withinRadius(5, 5, 6, 5, 0));
        assertFalse(BorderGeometry.withinRadius(0, 0, 0, 1, -1));
    }

    @Test
    public void paletteParsesHexAndFallsBack() {
        assertEquals(0x55FF55, BorderPalette.parse("#55FF55", 0));
        assertEquals(0x55FF55, BorderPalette.parse("55FF55", 0));
        assertEquals(0x223344, BorderPalette.parse("#11223344", 0) & 0xFFFFFF);
        assertEquals(0xAAAAAA, BorderPalette.parse("not-a-color", 0xAAAAAA));
        assertEquals(0xAAAAAA, BorderPalette.parse(null, 0xAAAAAA));
        assertEquals(0x55FF55, BorderPalette.defaults().rgb(BorderRelation.OWN));
    }

    @Test
    public void paletteAcceptsWildAliasAndKeepsDefaultsForMissingKeys() {
        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        config.set("own", "#112233");
        config.set("wild", "#445566");
        BorderPalette palette = BorderPalette.fromSection(config);
        assertEquals(0x112233, palette.rgb(BorderRelation.OWN));
        assertEquals(0x445566, palette.rgb(BorderRelation.WILDERNESS));
        assertEquals(BorderPalette.defaults().rgb(BorderRelation.ENEMY), palette.rgb(BorderRelation.ENEMY));
    }
}
