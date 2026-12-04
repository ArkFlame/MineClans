package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;

public class MapMarkersTest {

    @Test
    public void removalAlwaysRemovesTheMarker() {
        assertEquals(MapMarkers.MarkerAction.REMOVE, MapMarkers.claimAction(true, UUID.randomUUID(), true));
        assertEquals(MapMarkers.MarkerAction.REMOVE, MapMarkers.claimAction(true, null, false));
    }

    @Test
    public void aClaimWhoseOwnerIsCachedIsDrawn() {
        assertEquals(MapMarkers.MarkerAction.DRAW, MapMarkers.claimAction(false, UUID.randomUUID(), true));
    }

    @Test
    public void aClaimWhoseOwnerIsNotCachedRemovesTheOldMarkerInsteadOfKeepingItsPreviousOwner() {
        // The owner name is needed to draw the claim; the marker left behind would show the previous owner.
        assertEquals(MapMarkers.MarkerAction.REMOVE, MapMarkers.claimAction(false, UUID.randomUUID(), false));
    }

    @Test
    public void aStyleOnlyChangeWithNoOwnerOnlyRestyles() {
        assertEquals(MapMarkers.MarkerAction.RESTYLE_ONLY, MapMarkers.claimAction(false, null, false));
    }

    @Test
    public void claimMarkerIdKeepsTheDynmapFormat() {
        // Dynmap marker ids are stored on the map; changing the format would orphan every existing marker.
        assertEquals("faction_3_-4_world_nether", MapMarkers.claimMarkerId(3, -4, "world_nether"));
    }

    @Test
    public void chunkBoundsCoverSixteenBlocksForPositiveChunks() {
        assertArrayEquals(new double[] {32, 48, 48, 64}, MapMarkers.chunkBounds(2, 3), 0.0);
    }

    @Test
    public void chunkBoundsStayCorrectForNegativeChunks() {
        // Chunk -1 spans blocks -16 (inclusive) to 0 (exclusive); a plain division would get this wrong.
        assertArrayEquals(new double[] {-16, -32, 0, -16}, MapMarkers.chunkBounds(-1, -2), 0.0);
    }

    @Test
    public void relationFillMatchesTheDynmapPalette() {
        assertEquals(0x33CCFF, MapMarkers.relationFill(RelationType.ALLY));
        assertEquals(0xCC3333, MapMarkers.relationFill(RelationType.ENEMY));
        assertEquals(0x33CC33, MapMarkers.relationFill(RelationType.SAME_FACTION));
        assertEquals(0x00FF00, MapMarkers.relationFill(RelationType.NEUTRAL));
        assertEquals(0x00FF00, MapMarkers.relationFill(null));
    }

    @Test
    public void clanFillIsStableForTheSameId() {
        UUID id = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
        assertEquals(MapMarkers.clanFill(id), MapMarkers.clanFill(id));
    }

    @Test
    public void clanFillStaysInsideTheRgbRange() {
        for (int i = 0; i < 500; i++) {
            int colour = MapMarkers.clanFill(UUID.randomUUID());
            assertTrue(colour >= 0 && colour <= 0xFFFFFF);
        }
    }

    @Test
    public void differentClansGetDifferentColours() {
        Set<Integer> colours = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            colours.add(MapMarkers.clanFill(UUID.nameUUIDFromBytes(("clan-" + i).getBytes())));
        }
        assertTrue("64 clans should not share a handful of colours, got " + colours.size(), colours.size() >= 40);
    }

    @Test
    public void nullClanIsNeutralGreen() {
        assertEquals(MapMarkers.NEUTRAL_FILL, MapMarkers.clanFill(null));
    }

    @Test
    public void hsvPrimariesConvertExactly() {
        assertEquals(0xFF0000, MapMarkers.hsvToRgb(0, 1, 1));
        assertEquals(0x00FF00, MapMarkers.hsvToRgb(120, 1, 1));
        assertEquals(0x0000FF, MapMarkers.hsvToRgb(240, 1, 1));
        assertEquals(0x000000, MapMarkers.hsvToRgb(200, 1, 0));
        assertEquals(0xFFFFFF, MapMarkers.hsvToRgb(0, 0, 1));
    }

    @Test
    public void hueWrapsAtThreeSixty() {
        assertEquals(MapMarkers.hsvToRgb(10, 0.75f, 0.95f), MapMarkers.hsvToRgb(370, 0.75f, 0.95f));
        assertNotEquals(MapMarkers.hsvToRgb(10, 0.75f, 0.95f), MapMarkers.hsvToRgb(190, 0.75f, 0.95f));
    }

    @Test
    public void blueMapSetIdReplacesUnsafeCharacters() {
        assertEquals("mineclans_claims_world_nether", MapMarkers.blueMapSetId("world_nether"));
        assertEquals("mineclans_claims_my_world_2", MapMarkers.blueMapSetId("my world/2"));
        assertEquals("mineclans_claims_a-b", MapMarkers.blueMapSetId("a-b"));
    }

    @Test
    public void blueMapSetIdHasAFallbackForAMissingWorld() {
        assertEquals("mineclans_claims_unknown", MapMarkers.blueMapSetId(null));
    }
}
