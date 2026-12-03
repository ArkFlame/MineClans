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
}
