package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HologramPlacementTest {
    private static final double EPS = 1e-9;

    /** Player stands at feet (x, z) with eyes at 65.62; offset 1, vertical 6, horizontal 12 unless a test says so. */
    private static HologramPlacement.Point place(double x, double z, int blockX, int blockZ, double offset,
            double maxVertical, double maxHorizontal) {
        return HologramPlacement.compute(x, 65.62, z, blockX, blockZ, offset, maxVertical, maxHorizontal);
    }

    @Test
    public void centerOfChunkAtEyeLevelPlusOffset() {
        // Player at block (5, 5) of chunk (0, 0); the centre is (8, 8).
        HologramPlacement.Point p = place(5.5, 5.5, 5, 5, 1.0, 6.0, 12.0);
        assertEquals(8.0, p.x, EPS);
        assertEquals(8.0, p.z, EPS);
        assertEquals(66.62, p.y, EPS);
    }

    @Test
    public void cornerBlockUsesTheSameChunkCentre() {
        // Block (0, 0) and block (15, 15) are both in chunk (0, 0), so both aim at (8, 8).
        assertEquals(8.0, place(0.5, 0.5, 0, 0, 1.0, 6.0, 12.0).x, EPS);
        assertEquals(8.0, place(15.5, 15.5, 15, 15, 1.0, 6.0, 12.0).x, EPS);
        assertEquals(8.0, place(15.5, 15.5, 15, 15, 1.0, 6.0, 12.0).z, EPS);
    }

    @Test
    public void edgeBlockOfTheNextChunkAimsAtThatChunkCentre() {
        // Block 16 starts chunk (1, 0), whose centre is x = 24.
        HologramPlacement.Point p = place(16.5, 0.5, 16, 0, 1.0, 6.0, 12.0);
        assertEquals(24.0, p.x, EPS);
        assertEquals(8.0, p.z, EPS);
    }

    @Test
    public void standingExactlyOnTheCentreStaysThere() {
        HologramPlacement.Point p = place(8.0, 8.0, 8, 8, 1.0, 6.0, 12.0);
        assertEquals(8.0, p.x, EPS);
        assertEquals(8.0, p.z, EPS);
    }

    @Test
    public void farCentreIsPulledToMaxHorizontalDistanceAlongTheLine() {
        // Player at (0.5, 0.5); centre (8, 8) is 10.6 away. With a 5 block limit the point moves 5 along the line.
        HologramPlacement.Point p = place(0.5, 0.5, 0, 0, 1.0, 6.0, 5.0);
        double dx = p.x - 0.5;
        double dz = p.z - 0.5;
        assertEquals(5.0, Math.sqrt(dx * dx + dz * dz), EPS);
        assertEquals(dx, dz, EPS);
        assertEquals(0.5 + 5.0 / Math.sqrt(2.0), p.x, EPS);
    }

    @Test
    public void zeroHorizontalLimitKeepsTheHologramOverThePlayer() {
        HologramPlacement.Point p = place(0.5, 0.5, 0, 0, 1.0, 6.0, 0.0);
        assertEquals(0.5, p.x, EPS);
        assertEquals(0.5, p.z, EPS);
    }

    @Test
    public void negativeCoordinatesUseTheChunkThatContainsThem() {
        // Blocks -1 and -16 both lie in chunk -1 (blocks -16..-1), whose centre is -8.
        HologramPlacement.Point near = place(-1.5, -1.5, -1, -1, 1.0, 6.0, 12.0);
        assertEquals(-8.0, near.x, EPS);
        assertEquals(-8.0, near.z, EPS);
        HologramPlacement.Point edge = place(-15.5, -15.5, -16, -16, 1.0, 6.0, 12.0);
        assertEquals(-8.0, edge.x, EPS);
        assertEquals(-8.0, edge.z, EPS);
        // Block -17 starts chunk -2, whose centre is -24.
        HologramPlacement.Point next = place(-17.5, -17.5, -17, -17, 1.0, 6.0, 12.0);
        assertEquals(-24.0, next.x, EPS);
        assertEquals(-24.0, next.z, EPS);
    }

    @Test
    public void heightOffsetIsRelativeToTheEyeAndKeepsItsSign() {
        assertEquals(65.62 + 2.5, place(0.5, 0.5, 0, 0, 2.5, 6.0, 12.0).y, EPS);
        assertEquals(65.62 - 2.5, place(0.5, 0.5, 0, 0, -2.5, 6.0, 12.0).y, EPS);
    }

    @Test
    public void extremeHeightOffsetsAreClampedToTheVerticalLimit() {
        assertEquals(65.62 + 6.0, place(0.5, 0.5, 0, 0, 500.0, 6.0, 12.0).y, EPS);
        assertEquals(65.62 - 6.0, place(0.5, 0.5, 0, 0, -500.0, 6.0, 12.0).y, EPS);
        // A zero limit pins the hologram to the eye level, never into the ground or sky.
        assertEquals(65.62, place(0.5, 0.5, 0, 0, 3.0, 0.0, 12.0).y, EPS);
    }

    @Test
    public void lowWorldHeightStaysWithinTheLimitRelativeToTheEye() {
        HologramPlacement.Point p = HologramPlacement.compute(0.5, -63.0, 0.5, 0, 0, 1.0, 6.0, 12.0);
        assertEquals(-62.0, p.y, EPS);
        HologramPlacement.Point high = HologramPlacement.compute(0.5, 319.0, 0.5, 0, 0, 40.0, 6.0, 12.0);
        assertEquals(325.0, high.y, EPS);
    }
}
