package com.arkflame.mineclans.claims;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;

import org.bukkit.Chunk;
import org.bukkit.block.Block;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.services.DisbandTombstones;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.OrderedLanes;

/**
 * In-memory claim map plus the write-behind persistence of claim changes.
 *
 * <p>Every mutating call changes the maps synchronously under the monitor of this object and returns; it never
 * waits for the database. The chunk row write is queued in an {@link OrderedLanes} lane keyed by chunk, so a
 * claim, unclaim and re-claim of the same chunk reach the database in the order they were made, while different
 * chunks write in parallel. The lane is fed under the monitor (a cheap, non-blocking hand-off) but the write itself
 * runs on the database executor with no lock held.
 *
 * <p>If a queued write fails, or the clan is disbanding when it would run, the in-memory change is rolled back, but
 * only if the chunk is still in the state that change left it in. The caller's failure callback runs once.
 */
public class ClaimedChunks {

    /** Persistence used by this class. {@link ClaimedChunksDAO} implements it. */
    public interface Store {
        void claimChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName);

        void unclaimChunk(int chunkX, int chunkZ, String worldName, String serverName);

        /**
         * Writes every cell in one transaction, but only if none of them is already owned in the database.
         * Returns {@code false} with nothing written when one is owned; throws (with nothing written) on a failure.
         */
        default boolean claimChunksIfFree(UUID factionId, List<ClaimFillRules.Cell> cells, String worldName,
                String serverName) {
            throw new UnsupportedOperationException("this store has no batch claim");
        }

        Set<ChunkCoordinate> getClaimedChunks(UUID factionId);

        Map<UUID, Set<ChunkCoordinate>> getAllClaimedChunks();
    }

    /** Result of {@link #claimBatch}. Only {@link #OK} changes the in-memory claims. */
    public enum BatchOutcome {
        /** Every chunk is saved and cached. */
        OK,
        /** A chunk is already claimed in memory, or a batch or single write for it is still in flight. Nothing written. */
        BUSY,
        /** The database says a chunk is owned by someone. Nothing written. */
        TAKEN,
        /** The clan started disbanding, so the write was not admitted. Nothing written. */
        SKIPPED,
        /** The database refused the transaction. Nothing written, nothing cached. */
        FAILED
    }

    /** Everything outside the claim maps: the database executor, the disband guard, dynmap, redis and logging. */
    public interface Host {
        String localServerId();

        DisbandTombstones tombstones();

        /** Runs a database write on the database executor. The future fails when the write fails. */
        CompletableFuture<Void> runDatabaseWrite(Runnable write);

        void dynmapClaimed(ChunkCoordinate chunk, UUID factionId);

        void dynmapRemoved(int chunkX, int chunkZ, String worldName);

        void publishChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName, boolean removed);

        void warn(String message, Throwable error);
    }

    /** Thrown inside a queued write when the clan was disbanding and the write was not admitted. */
    static final class SkippedWriteException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        SkippedWriteException(UUID clanId) {
            super("clan " + clanId + " is being disbanded; chunk write skipped");
        }
    }

    private final FactionChunkMap factionChunkMap;
    private final WorldChunkMap worldChunkMap;
    private final Store store;
    private final Host host;
    private final OrderedLanes<String> chunkLanes = new OrderedLanes<>();
    private final List<ClaimReleaseListener> releaseListeners = new CopyOnWriteArrayList<>();
    /** Queued chunk writes that have not finished. Each completes normally; failures are handled in place. */
    private final Set<CompletableFuture<?>> pendingWrites = ConcurrentHashMap.newKeySet();
    /** Count of queued single-chunk writes per chunk key that have not finished. Guards {@link #claimBatch}. */
    private final Map<String, Integer> pendingByKey = new ConcurrentHashMap<>();
    /** Chunk keys held by a batch claim whose transaction is still running. Guarded by the monitor. */
    private final Set<String> reservedKeys = new java.util.HashSet<>();

    public ClaimedChunks(Store store) {
        this(store, true);
    }

    /**
     * @param store persistence layer
     * @param loadNow when false the caller must invoke {@link #loadAllClaimedChunks()}
     *                off the main thread before claims are queried
     */
    public ClaimedChunks(Store store, boolean loadNow) {
        this(store, loadNow, new ServerHost());
    }

    public ClaimedChunks(Store store, boolean loadNow, Host host) {
        this.store = store;
        this.host = host;
        this.factionChunkMap = new FactionChunkMap();
        this.worldChunkMap = new WorldChunkMap();
        if (loadNow) {
            loadAllClaimedChunks();
        }
    }

    private boolean isLocal(ChunkCoordinate chunk) {
        return chunk.getServerName().equals(host.localServerId());
    }

    private void claim(UUID factionId, Set<ChunkCoordinate> chunks, boolean updateDynmap) {
        factionChunkMap.addChunks(factionId, chunks);
        for (ChunkCoordinate chunk : chunks) {
            if (isLocal(chunk)) {
                worldChunkMap.addChunk(chunk);
                if (updateDynmap) {
                    host.dynmapClaimed(chunk, factionId);
                }
            }
        }
    }

    public void claim(UUID factionId, ChunkCoordinate chunk) {
        factionChunkMap.addChunk(factionId, chunk);
        if (isLocal(chunk)) {
            worldChunkMap.addChunk(chunk);
            host.dynmapClaimed(chunk, factionId);
        }
    }

    /** Registers a listener for claim releases (holograms use it to drop stale displays). Safe to call at any time. */
    public void addReleaseListener(ClaimReleaseListener listener) {
        if (listener != null) {
            releaseListeners.add(listener);
        }
    }

    /** Tells listeners a clan lost its land or was disbanded, so anything shown for that clan is removed. */
    public void notifyClanReleased(UUID factionId) {
        if (factionId == null) {
            return;
        }
        for (ClaimReleaseListener listener : releaseListeners) {
            try {
                listener.clanReleased(factionId);
            } catch (RuntimeException error) {
                host.warn("Claim release listener failed", error);
            }
        }
    }

    private void notifyChunkReleased(ChunkCoordinate chunk) {
        if (!isLocal(chunk)) {
            return;
        }
        for (ClaimReleaseListener listener : releaseListeners) {
            try {
                listener.chunkReleased(chunk);
            } catch (RuntimeException error) {
                host.warn("Claim release listener failed", error);
            }
        }
    }

    private void removeFromMemory(ChunkCoordinate chunk) {
        factionChunkMap.removeChunk(chunk.getFactionId(), chunk);
        if (isLocal(chunk)) {
            worldChunkMap.removeChunk(chunk);
            host.dynmapRemoved(chunk.getX(), chunk.getZ(), chunk.getWorldName());
        }
    }

    /**
     * Loads all claimed chunks from the database into memory
     */
    public void loadAllClaimedChunks() {
        // Clear existing data
        factionChunkMap.clear();
        worldChunkMap.clear();

        // Load all chunks from the database
        Map<UUID, Set<ChunkCoordinate>> allChunks = store.getAllClaimedChunks();

        // Populate the data structures. Dynmap is refreshed separately from the
        // main thread because Dynmap's API is not safe to call from here.
        for (Map.Entry<UUID, Set<ChunkCoordinate>> entry : allChunks.entrySet()) {
            claim(entry.getKey(), entry.getValue(), false);
        }
    }

    /**
     * Loads claimed chunks for a specific faction
     *
     * @param factionId The faction ID to load chunks for
     */
    public void loadClaimedChunks(UUID factionId) {
        claim(factionId, store.getClaimedChunks(factionId), true);
    }

    public void claimChunk(UUID claimingFaction, int x, int z, String worldName, String serverName,
            boolean publishUpdate) {
        claimChunk(claimingFaction, x, z, worldName, serverName, publishUpdate, null);
    }

    /**
     * Claims a chunk in memory (replacing any previous owner) and queues the row write. {@code onFailure} runs once,
     * on a database thread, if the queued write fails or is skipped; the in-memory claim is rolled back first.
     */
    public synchronized void claimChunk(UUID claimingFaction, int x, int z, String worldName, String serverName,
            boolean publishUpdate, Consumer<Throwable> onFailure) {
        unclaimChunk(x, z, worldName, serverName, publishUpdate, null);

        ChunkCoordinate chunk = new ChunkCoordinate(claimingFaction, x, z, worldName, serverName, null);
        claim(claimingFaction, chunk);

        if (publishUpdate) {
            // Broadcast once, straight after the in-memory change; the row write does not publish.
            host.publishChunk(claimingFaction, x, z, worldName, serverName, false);
            queueWrite(chunkKey(x, z, worldName, serverName), claimingFaction,
                    () -> store.claimChunk(claimingFaction, x, z, worldName, serverName),
                    () -> {
                        if (claimingFaction.equals(getClaimingFactionId(x, z, worldName, serverName))) {
                            ChunkCoordinate current = getChunkAt(x, z, worldName, serverName);
                            removeFromMemory(current);
                            // Undo the broadcast so remote servers do not keep a claim that never saved.
                            host.publishChunk(claimingFaction, x, z, worldName, serverName, true);
                        }
                    },
                    onFailure);
        }
    }

    public void claimChunk(UUID claimingFaction, int x, int z, String worldName, boolean publishUpdate) {
        claimChunk(claimingFaction, x, z, worldName, host.localServerId(), publishUpdate);
    }

    public boolean unclaimChunk(int x, int z, String worldName, boolean publishUpdate) {
        return unclaimChunk(x, z, worldName, host.localServerId(), publishUpdate);
    }

    public boolean unclaimChunk(int x, int z, String worldName, String serverName, boolean publishUpdate) {
        return unclaimChunk(x, z, worldName, serverName, publishUpdate, null);
    }

    /**
     * Removes a chunk claim in memory and queues the row delete. A failed delete restores the claim, if the chunk is
     * still unclaimed, and {@code onFailure} runs once.
     */
    public synchronized boolean unclaimChunk(int x, int z, String worldName, String serverName, boolean publishUpdate,
            Consumer<Throwable> onFailure) {
        ChunkCoordinate chunk = getChunkAt(x, z, worldName, serverName);
        if (chunk == null) {
            return false;
        }

        UUID factionId = chunk.getFactionId();
        removeFromMemory(chunk);
        notifyChunkReleased(chunk);

        if (publishUpdate) {
            // Broadcast once, straight after the in-memory change; the row delete does not publish.
            host.publishChunk(factionId, x, z, worldName, serverName, true);
            queueWrite(chunkKey(x, z, worldName, serverName), factionId,
                    () -> store.unclaimChunk(x, z, worldName, serverName),
                    () -> {
                        if (getChunkAt(x, z, worldName, serverName) == null) {
                            claim(factionId, chunk);
                            host.publishChunk(factionId, x, z, worldName, serverName, false);
                        }
                    },
                    onFailure);
        }

        return true;
    }

    public synchronized boolean unclaimOwnedChunk(UUID factionId, int x, int z, String worldName) {
        return factionId.equals(getClaimingFactionId(x, z, worldName)) && unclaimChunk(x, z, worldName, true);
    }

    /**
     * Drops every claim of a clan in memory and queues one row delete per chunk, each in that chunk's lane, so a
     * claim queued earlier for one of these chunks is still written before its delete.
     */
    public synchronized void unclaimAllChunks(UUID factionId) {
        for (ChunkCoordinate chunk : new HashSet<>(factionChunkMap.getChunks(factionId))) {
            removeFromMemory(chunk);
            notifyChunkReleased(chunk);
            queueWrite(chunkKey(chunk.getX(), chunk.getZ(), chunk.getWorldName(), chunk.getServerName()), factionId,
                    () -> store.unclaimChunk(chunk.getX(), chunk.getZ(), chunk.getWorldName(), chunk.getServerName()),
                    () -> {
                        if (getChunkAt(chunk.getX(), chunk.getZ(), chunk.getWorldName(), chunk.getServerName()) == null) {
                            claim(factionId, chunk);
                        }
                    },
                    null);
        }
        notifyClanReleased(factionId);
    }

    /**
     * Completes once every chunk write queued so far has finished. Failed writes do not fail this future; they are
     * reported through the failure callback of the call that queued them.
     */
    public CompletableFuture<Void> whenPersisted() {
        return CompletableFuture.allOf(pendingWrites.toArray(new CompletableFuture<?>[0]));
    }

    /**
     * Queues one chunk row write behind the earlier writes for the same chunk key. Must be called with the monitor
     * held, so the lane order matches the order of the in-memory changes. The write runs on the database executor
     * with no lock held, and only while the clan is not disbanding.
     */
    private void queueWrite(String key, UUID clanId, Runnable write, Runnable rollback, Consumer<Throwable> onFailure) {
        pendingByKey.merge(key, 1, Integer::sum);
        CompletableFuture<?> tracked = chunkLanes.submit(key,
                () -> host.runDatabaseWrite(() -> {
                    if (!host.tombstones().writeIfLive(clanId, write)) {
                        throw new SkippedWriteException(clanId);
                    }
                })).handle((ignored, error) -> {
                    if (error != null) {
                        onWriteFailed(unwrap(error), rollback, onFailure);
                    }
                    return null;
                });
        pendingWrites.add(tracked);
        tracked.whenComplete((ignored, error) -> {
            pendingWrites.remove(tracked);
            pendingByKey.computeIfPresent(key, (k, count) -> count <= 1 ? null : count - 1);
        });
    }

    /**
     * True while a batch claim holds this chunk. The claim rules refuse the chunk meanwhile, so a single claim cannot
     * slip in between the batch's check and its cache update.
     */
    public synchronized boolean isBatchReserved(int x, int z, String worldName, String serverName) {
        return reservedKeys.contains(chunkKey(x, z, worldName, serverName));
    }

    /**
     * All-or-nothing claim of {@code cells} for one clan, run on the calling (database) thread. The in-memory claims
     * stay untouched until the one transaction has committed; then every chunk is cached and broadcast together.
     *
     * <p>Steps: reserve the chunks (refused as {@link BatchOutcome#BUSY} if any is claimed in memory or has a write
     * in flight), write them in one transaction that refuses if the database already owns one ({@link
     * BatchOutcome#TAKEN}), then update the cache. If the transaction fails, nothing is cached.
     */
    public BatchOutcome claimBatch(UUID factionId, List<ClaimFillRules.Cell> cells, String worldName,
            boolean publishUpdate) {
        String serverName = host.localServerId();
        List<String> keys = new java.util.ArrayList<>(cells.size());
        synchronized (this) {
            for (ClaimFillRules.Cell cell : cells) {
                String key = chunkKey(cell.x, cell.z, worldName, serverName);
                if (reservedKeys.contains(key) || pendingByKey.containsKey(key)
                        || worldChunkMap.getChunk(cell.x, cell.z, worldName, serverName) != null) {
                    return BatchOutcome.BUSY;
                }
                keys.add(key);
            }
            reservedKeys.addAll(keys);
        }
        boolean[] written = new boolean[1];
        BatchOutcome failure = null;
        try {
            boolean live = host.tombstones().writeIfLive(factionId,
                    () -> written[0] = store.claimChunksIfFree(factionId, cells, worldName, serverName));
            if (!live) {
                failure = BatchOutcome.SKIPPED;
            } else if (!written[0]) {
                failure = BatchOutcome.TAKEN;
            }
        } catch (RuntimeException error) {
            host.warn("MineClans could not save a batch of chunk claims; nothing was claimed", error);
            failure = BatchOutcome.FAILED;
        }
        synchronized (this) {
            reservedKeys.removeAll(keys);
            if (failure != null) {
                return failure;
            }
            // Committed: cache and broadcast in the same monitor section so no reader sees a half-batch.
            for (ClaimFillRules.Cell cell : cells) {
                ChunkCoordinate existing = getChunkAt(cell.x, cell.z, worldName, serverName);
                if (existing != null) {
                    removeFromMemory(existing);
                }
                ChunkCoordinate chunk = new ChunkCoordinate(factionId, cell.x, cell.z, worldName, serverName, null);
                claim(factionId, chunk);
                if (publishUpdate) {
                    host.publishChunk(factionId, cell.x, cell.z, worldName, serverName, false);
                }
            }
        }
        return BatchOutcome.OK;
    }

    private void onWriteFailed(Throwable cause, Runnable rollback, Consumer<Throwable> onFailure) {
        synchronized (this) {
            rollback.run();
        }
        host.warn("MineClans could not save a chunk claim change; the change was rolled back", cause);
        if (onFailure != null) {
            onFailure.accept(cause);
        }
    }

    private static Throwable unwrap(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    private static String chunkKey(int x, int z, String worldName, String serverName) {
        return worldName + "|" + serverName + "|" + x + "|" + z;
    }

    public boolean isChunkClaimed(int x, int z, String worldName, String serverName) {
        ChunkCoordinate chunk = worldChunkMap.getChunk(x, z, worldName, serverName);
        if (chunk == null) {
            return false;
        }

        UUID factionId = chunk.getFactionId();
        if (factionId == null) {
            return false;
        }

        return true;
    }

    public ChunkCoordinate getChunkAt(int x, int z, String worldName, String serverName) {
        return worldChunkMap.getChunk(x, z, worldName, serverName);
    }

    public Set<ChunkCoordinate> getClaimedChunks(UUID factionId) {
        return factionChunkMap.getChunks(factionId);
    }

    public int getClaimedChunkCount(UUID factionId) {
        return factionChunkMap.getChunkCount(factionId);
    }

    public Set<ChunkCoordinate> getAllClaimedChunks() {
        return worldChunkMap.getAllChunks();
    }

    public Set<UUID> getClaimedFactionIds() {
        return new java.util.HashSet<>(factionChunkMap.getFactionsWithClaims());
    }

    public void refreshDynmap() {
        for (ChunkCoordinate chunk : getAllClaimedChunks()) {
            host.dynmapClaimed(chunk, chunk.getFactionId());
        }
    }

    public UUID getClaimingFactionId(int x, int z, String worldName, String serverName) {
        ChunkCoordinate chunk = getChunkAt(x, z, worldName, serverName);
        return chunk == null ? null : chunk.getFactionId();
    }

    // Convenience methods that use current server and world
    public boolean isChunkClaimed(int x, int z, String worldName) {
        return isChunkClaimed(x, z, worldName, host.localServerId());
    }

    public ChunkCoordinate getChunkAt(int x, int z, String worldName) {
        return getChunkAt(x, z, worldName, host.localServerId());
    }

    public UUID getClaimingFactionId(int x, int z, String worldName) {
        return getClaimingFactionId(x, z, worldName, host.localServerId());
    }

    public boolean isChunkClaimed(Chunk chunk) {
        return isChunkClaimed(chunk.getX(), chunk.getZ(), chunk.getWorld().getName(), host.localServerId());
    }

    public ChunkCoordinate getChunkAt(Chunk chunk) {
        if (chunk == null) {
            return null;
        }
        return getChunkAt(chunk.getX(), chunk.getZ(), chunk.getWorld().getName(), host.localServerId());
    }

    public ChunkCoordinate getChunkAt(Block block) {
        return getChunkAt(block.getX() >> 4, block.getZ() >> 4, block.getWorld().getName(), host.localServerId());
    }

    public UUID getClaimingFactionId(Chunk chunk) {
        return getClaimingFactionId(chunk.getX(), chunk.getZ(), chunk.getWorld().getName(), host.localServerId());
    }

    public void claimChunk(UUID claimingFaction, Chunk chunk, boolean publishUpdate) {
        claimChunk(claimingFaction, chunk.getX(), chunk.getZ(), chunk.getWorld().getName(), publishUpdate);
    }

    public boolean isChunkClaimed(LocationData homeLocation) {
        int chunkX = homeLocation.getBlockX() >> 4;
        int chunkZ = homeLocation.getBlockZ() >> 4;
        String worldName = homeLocation.getWorldName();
        return isChunkClaimed(chunkX, chunkZ, worldName, host.localServerId());
    }

    public ChunkCoordinate getChunkAt(LocationData homeLocation) {
        int chunkX = homeLocation.getBlockX() >> 4;
        int chunkZ = homeLocation.getBlockZ() >> 4;
        String worldName = homeLocation.getWorldName();
        return getChunkAt(chunkX, chunkZ, worldName, host.localServerId());
    }

    /** Production wiring: the running plugin supplies the executor, the tombstones, dynmap and redis. */
    private static final class ServerHost implements Host {
        @Override
        public String localServerId() {
            return MineClans.getServerId();
        }

        @Override
        public DisbandTombstones tombstones() {
            return MineClans.getInstance().getDisbandTombstones();
        }

        @Override
        public CompletableFuture<Void> runDatabaseWrite(Runnable write) {
            return MineClans.getInstance().getDatabaseExecutor().run(write::run);
        }

        /** Every claim change reaches both web maps through this one host call, so the two layers never drift. */
        @Override
        public void dynmapClaimed(ChunkCoordinate chunk, UUID factionId) {
            MineClans clans = MineClans.getInstance();
            clans.getDynmapIntegration().updateFactionClaim(chunk, factionId);
            if (clans.getBlueMapIntegration() != null) {
                clans.getBlueMapIntegration().updateFactionClaim(chunk, factionId);
            }
        }

        @Override
        public void dynmapRemoved(int chunkX, int chunkZ, String worldName) {
            MineClans clans = MineClans.getInstance();
            clans.getDynmapIntegration().removeFactionClaim(chunkX, chunkZ, worldName);
            if (clans.getBlueMapIntegration() != null) {
                clans.getBlueMapIntegration().removeFactionClaim(chunkX, chunkZ, worldName);
            }
        }

        @Override
        public void publishChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName,
                boolean removed) {
            MineClans.getInstance().getRedisProvider().updateChunk(factionId, chunkX, chunkZ, worldName, serverName,
                    removed);
        }

        @Override
        public void warn(String message, Throwable error) {
            MineClans.getInstance().getLogger().log(Level.WARNING, message, error);
        }
    }
}
