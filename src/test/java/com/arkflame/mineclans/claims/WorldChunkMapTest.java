package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;

import java.util.Collections;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.ChunkCoordinate;

public class WorldChunkMapTest {
    @Test
    public void removingPreviousOwnerDoesNotRemoveReplacement() {
        WorldChunkMap map = new WorldChunkMap();
        ChunkCoordinate previous = new ChunkCoordinate(UUID.randomUUID(), 12, -8, "world", "server", null);
        ChunkCoordinate replacement = new ChunkCoordinate(UUID.randomUUID(), 12, -8, "world", "server", null);
        map.addChunk(previous);
        map.addChunk(replacement);

        assertFalse(map.removeChunk(previous));
        assertSame(replacement, map.getChunk(12, -8, "world", "server"));
        assertEquals(Collections.singleton(replacement), map.getAllChunks());
    }

    @Test
    public void packedKeysKeepNearbyAndNegativeCoordinatesApart() {
        WorldChunkMap map = new WorldChunkMap();
        UUID faction = UUID.randomUUID();
        ChunkCoordinate negative = new ChunkCoordinate(faction, -1, 0, "world", "server", null);
        ChunkCoordinate swapped = new ChunkCoordinate(faction, 0, -1, "world", "server", null);
        ChunkCoordinate far = new ChunkCoordinate(faction, 1 << 20, -(1 << 20), "world", "server", null);
        map.addChunk(negative);
        map.addChunk(swapped);
        map.addChunk(far);

        assertSame(negative, map.getChunk(-1, 0, "world", "server"));
        assertSame(swapped, map.getChunk(0, -1, "world", "server"));
        assertSame(far, map.getChunk(1 << 20, -(1 << 20), "world", "server"));
        assertEquals(null, map.getChunk(0, 0, "world", "server"));
        assertEquals(3, map.getChunksInWorld("world", "server").size());
    }

    @Test
    public void emptiedWorldIsRemovedAndCanBeRefilled() {
        WorldChunkMap map = new WorldChunkMap();
        ChunkCoordinate chunk = new ChunkCoordinate(UUID.randomUUID(), 5, 7, "world", "server", null);
        map.addChunk(chunk);

        assertEquals(true, map.removeChunk(chunk));
        assertEquals(null, map.getChunk(5, 7, "world", "server"));
        assertEquals(0, map.getChunksInWorld("world", "server").size());

        map.addChunk(chunk);
        assertSame(chunk, map.getChunk(5, 7, "world", "server"));
    }

    @Test
    public void equalChunkCoordinatesHaveEqualHashCodes() {
        UUID faction = UUID.randomUUID();
        ChunkCoordinate first = new ChunkCoordinate(faction, 3, -9, "world", "server", null);
        ChunkCoordinate second = new ChunkCoordinate(faction, 3, -9, "world", "server", null);
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }
}
