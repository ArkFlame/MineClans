package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MovementGeometryTest {
    @Test
    public void chunkOfUsesSixteenBlocksPerChunkIncludingNegatives() {
        assertEquals(0, MovementGeometry.chunkOf(15));
        assertEquals(1, MovementGeometry.chunkOf(16));
        assertEquals(-1, MovementGeometry.chunkOf(-1));
        assertEquals(-1, MovementGeometry.chunkOf(-16));
        assertEquals(-2, MovementGeometry.chunkOf(-17));
    }

    @Test
    public void sameChunkInSameWorldIsNotAChange() {
        assertFalse(MovementGeometry.changedChunk(true, 1, 1, 14, 15));
    }

    @Test
    public void crossingAChunkBorderIsAChange() {
        assertTrue(MovementGeometry.changedChunk(true, 15, 0, 16, 0));
        assertTrue(MovementGeometry.changedChunk(true, 0, 15, 0, 16));
        // Negative side: block -1 is chunk -1, block 0 is chunk 0.
        assertTrue(MovementGeometry.changedChunk(true, -1, 0, 0, 0));
    }

    @Test
    public void worldChangeIsAChangeEvenInsideTheSameChunkCoordinates() {
        assertTrue(MovementGeometry.changedChunk(false, 3, 3, 3, 3));
    }

    @Test
    public void rotationOnlyRequiresSameWorldAndExactPosition() {
        assertTrue(MovementGeometry.isRotationOnly(true, 1.5, 64, 2.5, 1.5, 64, 2.5));
        assertFalse(MovementGeometry.isRotationOnly(true, 1.5, 64, 2.5, 1.6, 64, 2.5));
        assertFalse(MovementGeometry.isRotationOnly(false, 1.5, 64, 2.5, 1.5, 64, 2.5));
    }

    @Test
    public void cancelRadiusIsStrictlyGreaterThanOneBlockSquared() {
        assertFalse(MovementGeometry.isBeyondCancelRadius(true, 1.0));
        assertTrue(MovementGeometry.isBeyondCancelRadius(true, 1.0001));
        assertTrue(MovementGeometry.isBeyondCancelRadius(false, 0.0));
    }
}
