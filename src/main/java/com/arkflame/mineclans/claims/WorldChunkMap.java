package com.arkflame.mineclans.claims;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Manages a mapping between chunk coordinates and chunk data across servers and worlds.
 *
 * Lookups run on hot paths (block break, placement, piston and explosion checks), so the
 * innermost level is keyed by a primitive long that packs the chunk x and z. This avoids
 * boxing two Integers and walking two extra map levels per lookup.
 */
public class WorldChunkMap {
    // server -> world -> packed(x, z) -> chunk
    private final Map<String, Map<String, Map<Long, ChunkCoordinate>>> chunkData = new ConcurrentHashMap<>();

    // Keep a flat set of all chunks for easy access
    private final Set<ChunkCoordinate> allChunks = ConcurrentHashMap.newKeySet();

    /** Packs chunk coordinates into one key. Distinct (x, z) pairs always map to distinct keys. */
    static long packKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /**
     * Clear all data from the map
     */
    public synchronized void clear() {
        chunkData.clear();
        allChunks.clear();
    }

    /**
     * Add a chunk to the map
     *
     * @param chunk The chunk to add
     */
    public synchronized void addChunk(ChunkCoordinate chunk) {
        String serverName = chunk.getServerName();
        String worldName = chunk.getWorldName();
        long key = packKey(chunk.getX(), chunk.getZ());

        ChunkCoordinate replaced = chunkData.computeIfAbsent(serverName, s -> new ConcurrentHashMap<>())
                .computeIfAbsent(worldName, w -> new ConcurrentHashMap<>())
                .put(key, chunk);

        if (replaced != null) {
            allChunks.remove(replaced);
        }
        allChunks.add(chunk);
    }

    /**
     * Remove a chunk from the map
     *
     * @param chunk The chunk to remove
     * @return true if the chunk was removed, false otherwise
     */
    public synchronized boolean removeChunk(ChunkCoordinate chunk) {
        String serverName = chunk.getServerName();
        String worldName = chunk.getWorldName();
        long key = packKey(chunk.getX(), chunk.getZ());

        // Get the maps
        Map<String, Map<Long, ChunkCoordinate>> worldMap = chunkData.get(serverName);
        if (worldMap == null) return false;

        Map<Long, ChunkCoordinate> chunks = worldMap.get(worldName);
        if (chunks == null) return false;

        // Remove the chunk
        if (!chunks.remove(key, chunk)) return false;

        // Clean up empty maps
        if (chunks.isEmpty()) {
            worldMap.remove(worldName);
            if (worldMap.isEmpty()) {
                chunkData.remove(serverName);
            }
        }

        // Remove from flat set
        allChunks.remove(chunk);

        return true;
    }

    /**
     * Get a chunk from the map
     *
     * @param x The chunk x coordinate
     * @param z The chunk z coordinate
     * @param serverName The server name
     * @param worldName The world name
     * @return The chunk, or null if not found
     */
    public ChunkCoordinate getChunk(int x, int z, String worldName, String serverName) {
        Map<String, Map<Long, ChunkCoordinate>> worldMap = chunkData.get(serverName);
        if (worldMap == null) return null;

        Map<Long, ChunkCoordinate> chunks = worldMap.get(worldName);
        if (chunks == null) return null;

        return chunks.get(packKey(x, z));
    }

    /**
     * Get all chunks for a specific world
     *
     * @param serverName The server name
     * @param worldName The world name
     * @return A set of chunks in the world
     */
    public Set<ChunkCoordinate> getChunksInWorld(String worldName, String serverName) {
        Set<ChunkCoordinate> result = ConcurrentHashMap.newKeySet();

        Map<String, Map<Long, ChunkCoordinate>> worldMap = chunkData.get(serverName);
        if (worldMap == null) return result;

        Map<Long, ChunkCoordinate> chunks = worldMap.get(worldName);
        if (chunks == null) return result;

        result.addAll(chunks.values());
        return result;
    }

    /**
     * Get all chunks across all servers and worlds
     *
     * @return A set of all chunks
     */
    public Set<ChunkCoordinate> getAllChunks() {
        return allChunks;
    }

    /**
     * Get the total number of claimed chunks
     *
     * @return The number of chunks
     */
    public int getTotalChunkCount() {
        return allChunks.size();
    }
}
