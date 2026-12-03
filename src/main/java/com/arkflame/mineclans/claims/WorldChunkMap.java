package com.arkflame.mineclans.claims;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Manages a mapping between chunk coordinates and chunk data across servers and worlds.
 *
 * Lookups run on hot paths (block break, placement, piston and explosion checks), so the innermost level is a
 * primitive-keyed {@link LongObjectMap} keyed by a long that packs the chunk x and z. A lookup therefore allocates
 * nothing: the key is never boxed and no view or iterator is created.
 *
 * Readers (region threads) take the read lock; writers take the write lock. The nested maps are plain maps that
 * only this lock protects, so a reader never sees a half-updated table.
 */
public class WorldChunkMap {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    // server -> world -> packed(x, z) -> chunk. Guarded by lock.
    private final Map<String, Map<String, LongObjectMap<ChunkCoordinate>>> chunkData = new HashMap<>();

    // Keep a flat set of all chunks for easy access
    private final Set<ChunkCoordinate> allChunks = ConcurrentHashMap.newKeySet();

    /** Packs chunk coordinates into one key. Distinct (x, z) pairs always map to distinct keys. */
    static long packKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /**
     * Clear all data from the map
     */
    public void clear() {
        lock.writeLock().lock();
        try {
            chunkData.clear();
            allChunks.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Add a chunk to the map
     *
     * @param chunk The chunk to add
     */
    public void addChunk(ChunkCoordinate chunk) {
        String serverName = chunk.getServerName();
        String worldName = chunk.getWorldName();
        long key = packKey(chunk.getX(), chunk.getZ());

        lock.writeLock().lock();
        try {
            ChunkCoordinate replaced = worldIndexCreating(serverName, worldName).put(key, chunk);
            if (replaced != null) {
                allChunks.remove(replaced);
            }
            allChunks.add(chunk);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Remove a chunk from the map
     *
     * @param chunk The chunk to remove
     * @return true if the chunk was removed, false otherwise
     */
    public boolean removeChunk(ChunkCoordinate chunk) {
        String serverName = chunk.getServerName();
        String worldName = chunk.getWorldName();
        long key = packKey(chunk.getX(), chunk.getZ());

        lock.writeLock().lock();
        try {
            Map<String, LongObjectMap<ChunkCoordinate>> worldMap = chunkData.get(serverName);
            if (worldMap == null) return false;

            LongObjectMap<ChunkCoordinate> chunks = worldMap.get(worldName);
            if (chunks == null) return false;

            // Remove the chunk only if it is the one stored under this key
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
        } finally {
            lock.writeLock().unlock();
        }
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
        long key = packKey(x, z);
        lock.readLock().lock();
        try {
            Map<String, LongObjectMap<ChunkCoordinate>> worldMap = chunkData.get(serverName);
            if (worldMap == null) return null;

            LongObjectMap<ChunkCoordinate> chunks = worldMap.get(worldName);
            if (chunks == null) return null;

            return chunks.get(key);
        } finally {
            lock.readLock().unlock();
        }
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

        lock.readLock().lock();
        try {
            Map<String, LongObjectMap<ChunkCoordinate>> worldMap = chunkData.get(serverName);
            if (worldMap == null) return result;

            LongObjectMap<ChunkCoordinate> chunks = worldMap.get(worldName);
            if (chunks == null) return result;

            chunks.forEachValue(result::add);
        } finally {
            lock.readLock().unlock();
        }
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

    /** Returns the index for a server and world, creating it when missing. Caller must hold the write lock. */
    private LongObjectMap<ChunkCoordinate> worldIndexCreating(String serverName, String worldName) {
        Map<String, LongObjectMap<ChunkCoordinate>> worldMap =
                chunkData.computeIfAbsent(serverName, s -> new HashMap<>());
        return worldMap.computeIfAbsent(worldName, w -> new LongObjectMap<>());
    }
}
