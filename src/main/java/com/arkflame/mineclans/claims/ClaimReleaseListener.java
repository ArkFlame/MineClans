package com.arkflame.mineclans.claims;

import java.util.UUID;

import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Told, on the thread that made the in-memory change, when a claim stops existing. Implementations must not block;
 * they should hand any world work to the owning thread.
 */
public interface ClaimReleaseListener {
    /** A local chunk was unclaimed. {@code chunk} still carries the owner that held it. */
    void chunkReleased(ChunkCoordinate chunk);

    /** A clan lost its claims (unclaim-all) or was disbanded. */
    void clanReleased(UUID factionId);
}
