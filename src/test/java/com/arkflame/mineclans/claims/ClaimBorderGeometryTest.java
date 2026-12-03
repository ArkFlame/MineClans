package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimBorderGeometry.Ownership;
import com.arkflame.mineclans.claims.ClaimBorderGeometry.Points;
import com.arkflame.mineclans.claims.ClaimBorderGeometry.Settings;

public class ClaimBorderGeometryTest {
    private static final Object ALPHA = "alpha";
    private static final Object BETA = "beta";

    /** Chunk ownership for tests. Unlisted chunks are unclaimed. */
    private static final class Grid implements Ownership {
        private final Map<String, Object> owners = new HashMap<>();

        Grid claim(int chunkX, int chunkZ, Object owner) {
            owners.put(chunkX + "," + chunkZ, owner);
            return this;
        }

        @Override
        public Object ownerOf(int chunkX, int chunkZ) {
            return owners.get(chunkX + "," + chunkZ);
        }
    }

    private static Points collect(Grid grid, Object viewer, int cx, int cz, int radius, int perEdge, int cap) {
        Points out = new Points(cap);
        ClaimBorderGeometry.collect(grid, viewer, cx, cz, radius, perEdge, out);
        return out;
    }

    private static int countAt(Points points, double x, double z) {
        int hits = 0;
        for (int i = 0; i < points.size(); i++) {
            if (points.x(i) == x && points.z(i) == z) {
                hits++;
            }
        }
        return hits;
    }

    /** Samples on the line x == lineX with z strictly between the two bounds. */
    private static int countOnVerticalLine(Points points, double lineX, double exclusiveMinZ,
            double exclusiveMaxZ) {
        int hits = 0;
        for (int i = 0; i < points.size(); i++) {
            if (points.x(i) == lineX && points.z(i) > exclusiveMinZ && points.z(i) < exclusiveMaxZ) {
                hits++;
            }
        }
        return hits;
    }

    @Test
    public void isolatedClaimDrawsAllFourEdgesWithEightSamplesEach() {
        Points points = collect(new Grid().claim(0, 0, ALPHA), BETA, 0, 0, 0, 8, 100);
        assertEquals(32, points.size());
        for (int i = 0; i < points.size(); i++) {
            assertFalse("enemy claim must use the enemy style", points.isOwn(i));
        }
    }

    @Test
    public void ownClaimSamplesAreFlaggedOwn() {
        Points points = collect(new Grid().claim(0, 0, ALPHA), ALPHA, 0, 0, 0, 8, 100);
        assertEquals(32, points.size());
        for (int i = 0; i < points.size(); i++) {
            assertTrue(points.isOwn(i));
        }
    }

    @Test
    public void isolatedChunkCornersAppearExactlyOnce() {
        Points points = collect(new Grid().claim(0, 0, ALPHA), ALPHA, 0, 0, 0, 8, 100);
        assertEquals(1, countAt(points, 0, 0));
        assertEquals(1, countAt(points, 16, 0));
        assertEquals(1, countAt(points, 16, 16));
        assertEquals(1, countAt(points, 0, 16));
    }

    @Test
    public void oneSamplePerEdgeLandsOnTheFourCorners() {
        Points points = collect(new Grid().claim(0, 0, ALPHA), ALPHA, 0, 0, 0, 1, 100);
        assertEquals(4, points.size());
        assertEquals(1, countAt(points, 0, 0));
        assertEquals(1, countAt(points, 16, 0));
        assertEquals(1, countAt(points, 16, 16));
        assertEquals(1, countAt(points, 0, 16));
    }

    @Test
    public void sharedEdgeBetweenOwnClaimsIsNotDrawn() {
        Grid grid = new Grid().claim(0, 0, ALPHA).claim(1, 0, ALPHA);
        Points points = collect(grid, ALPHA, 0, 0, 1, 8, 1000);
        // Each chunk draws three edges; the shared x = 16 edge is skipped on both sides.
        assertEquals(48, points.size());
        assertEquals(0, countOnVerticalLine(points, 16, 0, 16));
    }

    @Test
    public void sharedOwnEdgeIsSkippedEvenWhenNeighbourIsOutOfView() {
        Grid grid = new Grid().claim(0, 0, ALPHA).claim(1, 0, ALPHA);
        Points points = collect(grid, ALPHA, 0, 0, 0, 8, 1000);
        assertEquals(24, points.size());
    }

    @Test
    public void enemyBorderIsDrawnOnceFromTheFirstChunk() {
        Grid grid = new Grid().claim(0, 0, ALPHA).claim(1, 0, BETA);
        Points points = collect(grid, ALPHA, 0, 0, 1, 8, 1000);
        // Chunk (0,0) draws all four edges (32). Chunk (1,0) skips its west edge (24).
        assertEquals(56, points.size());
        // The shared line has 7 strictly interior samples (z = 2..14), not 14.
        assertEquals(7, countOnVerticalLine(points, 16, 0, 16));
        for (int i = 0; i < points.size(); i++) {
            if (points.x(i) == 16 && points.z(i) > 0 && points.z(i) < 16) {
                assertTrue("shared border is drawn in the drawing claim's style", points.isOwn(i));
            }
        }
    }

    @Test
    public void enemyEdgeToOutOfViewNeighbourIsStillDrawn() {
        Grid grid = new Grid().claim(0, 0, ALPHA).claim(1, 0, BETA);
        Points points = collect(grid, ALPHA, 0, 0, 0, 8, 1000);
        assertEquals(32, points.size());
        assertEquals(7, countOnVerticalLine(points, 16, 0, 16));
    }

    @Test
    public void interiorOfAThreeByThreeOwnBlockIsNotDrawn() {
        Grid grid = new Grid();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                grid.claim(x, z, ALPHA);
            }
        }
        Points points = collect(grid, ALPHA, 0, 0, 1, 8, 1000);
        // Twelve outward edges of eight samples each.
        assertEquals(96, points.size());
        for (int i = 0; i < points.size(); i++) {
            double x = points.x(i);
            double z = points.z(i);
            boolean onOuterBoundary = x == -16 || x == 32 || z == -16 || z == 32;
            assertTrue("sample (" + x + ", " + z + ") lies inside the block", onOuterBoundary);
        }
    }

    @Test
    public void unclaimedViewerAreaDrawsNothing() {
        Points points = collect(new Grid(), ALPHA, 0, 0, 2, 8, 1000);
        assertEquals(0, points.size());
    }

    @Test
    public void nearestChunksFillTheCapFirst() {
        Grid grid = new Grid().claim(0, 0, ALPHA).claim(1, 0, ALPHA);
        // The centre chunk draws three edges (24 samples) and exactly fills the cap.
        Points points = collect(grid, ALPHA, 0, 0, 1, 8, 24);
        assertEquals(24, points.size());
        for (int i = 0; i < points.size(); i++) {
            assertTrue("sample from the far chunk got past the cap", points.x(i) <= 16);
        }
    }

    @Test
    public void capacityIsAHardLimitAndIsNeverExceeded() {
        Grid grid = new Grid();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                grid.claim(x, z, BETA);
            }
        }
        Points points = collect(grid, ALPHA, 0, 0, 4, 8, 10);
        assertEquals(10, points.size());
        assertEquals(10, points.capacity());
    }

    @Test
    public void collectClearsThePreviousResult() {
        Points points = new Points(100);
        Grid grid = new Grid().claim(0, 0, ALPHA);
        ClaimBorderGeometry.collect(grid, BETA, 0, 0, 0, 8, points);
        int first = points.size();
        ClaimBorderGeometry.collect(grid, BETA, 0, 0, 0, 8, points);
        assertEquals(first, points.size());
    }

    @Test
    public void settingsClampDensityToSamplesPerEdge() {
        assertEquals(8, new Settings(true, 0.5, 1, 400, 20).pointsPerEdge());
        assertEquals(16, new Settings(true, 1.0, 1, 400, 20).pointsPerEdge());
        assertEquals(16, new Settings(true, 5.0, 1, 400, 20).pointsPerEdge());
        assertEquals(1, new Settings(true, 0.0, 1, 400, 20).pointsPerEdge());
        assertEquals(1, new Settings(true, 0.01, 1, 400, 20).pointsPerEdge());
        assertEquals(1, new Settings(true, Double.NaN, 1, 400, 20).pointsPerEdge());
    }

    @Test
    public void settingsClampViewRadiusAndRefresh() {
        assertEquals(0, new Settings(true, 0.5, -3, 400, 20).viewRadius);
        assertEquals(ClaimBorderGeometry.MAX_VIEW_RADIUS, new Settings(true, 0.5, 99, 400, 20).viewRadius);
        assertEquals(1L, new Settings(true, 0.5, 1, 400, 0).refreshTicks);
    }

    @Test
    public void spawnCapIsSplitAcrossHeightLayers() {
        assertEquals(133, new Settings(true, 0.5, 1, 400, 20).maxSamples(3));
        assertEquals(0, new Settings(true, 0.5, 1, 2, 20).maxSamples(3));
    }

    @Test
    public void disabledFlagIsCarriedThrough() {
        assertFalse(new Settings(false, 0.5, 1, 400, 20).enabled);
    }
}
