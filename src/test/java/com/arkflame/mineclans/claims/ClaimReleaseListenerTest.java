package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;

import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.services.DisbandTombstones;

/** Release listeners see unclaims and unclaim-alls of local chunks, with fake persistence and host. */
public class ClaimReleaseListenerTest {
    private static final String LOCAL = "local";
    private static final String REMOTE = "remote";
    private static final String WORLD = "world";

    private final UUID clan = UUID.randomUUID();
    private final List<String> released = new ArrayList<>();
    private final List<String> clans = new ArrayList<>();

    private ClaimedChunks newClaims() {
        ClaimedChunks.Store store = new ClaimedChunks.Store() {
            @Override
            public void claimChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName) {
            }

            @Override
            public void unclaimChunk(int chunkX, int chunkZ, String worldName, String serverName) {
            }

            @Override
            public Set<ChunkCoordinate> getClaimedChunks(UUID factionId) {
                return Collections.emptySet();
            }

            @Override
            public Map<UUID, Set<ChunkCoordinate>> getAllClaimedChunks() {
                return Collections.emptyMap();
            }
        };
        ClaimedChunks.Host host = new ClaimedChunks.Host() {
            private final DisbandTombstones tombstones = new DisbandTombstones();

            @Override
            public String localServerId() {
                return LOCAL;
            }

            @Override
            public DisbandTombstones tombstones() {
                return tombstones;
            }

            @Override
            public CompletableFuture<Void> runDatabaseWrite(Runnable write) {
                write.run();
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public void dynmapClaimed(ChunkCoordinate chunk, UUID factionId) {
            }

            @Override
            public void dynmapRemoved(int chunkX, int chunkZ, String worldName) {
            }

            @Override
            public void publishChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName,
                    boolean removed) {
            }

            @Override
            public void warn(String message, Throwable error) {
            }
        };
        ClaimedChunks claims = new ClaimedChunks(store, false, host);
        claims.addReleaseListener(new ClaimReleaseListener() {
            @Override
            public void chunkReleased(ChunkCoordinate chunk) {
                released.add(chunk.getX() + "," + chunk.getZ() + "@" + chunk.getServerName());
            }

            @Override
            public void clanReleased(UUID factionId) {
                clans.add(factionId.toString());
            }
        });
        return claims;
    }

    @Test
    public void unclaimingALocalChunkReportsItWithoutReleasingTheWholeClan() {
        ClaimedChunks claims = newClaims();
        claims.claimChunk(clan, 3, -4, WORLD, LOCAL, false);

        assertTrue(claims.unclaimChunk(3, -4, WORLD, LOCAL, false));

        assertEquals(Collections.singletonList("3,-4@local"), released);
        assertTrue(clans.isEmpty());
    }

    @Test
    public void remoteAndUnknownChunksAreNeverReportedAsLocalReleases() {
        ClaimedChunks claims = newClaims();
        claims.claimChunk(clan, 1, 1, WORLD, REMOTE, false);

        // Remote chunks are not indexed locally, so they cannot be unclaimed here and nothing is reported.
        assertFalse(claims.unclaimChunk(1, 1, WORLD, REMOTE, false));
        assertFalse(claims.unclaimChunk(9, 9, WORLD, LOCAL, false));

        assertTrue(released.isEmpty());
    }

    @Test
    public void unclaimAllReportsEachLocalChunkAndTheClan() {
        ClaimedChunks claims = newClaims();
        claims.claimChunk(clan, 0, 0, WORLD, LOCAL, false);
        claims.claimChunk(clan, 1, 0, WORLD, LOCAL, false);

        claims.unclaimAllChunks(clan);

        assertEquals(new HashSet<>(Arrays.asList("0,0@local", "1,0@local")), new HashSet<>(released));
        assertEquals(Collections.singletonList(clan.toString()), clans);
    }

    @Test
    public void disbandNotificationReachesListenersWithoutAnyClaims() {
        ClaimedChunks claims = newClaims();

        claims.notifyClanReleased(clan);

        assertEquals(Collections.singletonList(clan.toString()), clans);
    }

    @Test
    public void aFailingListenerDoesNotStopTheOthers() {
        ClaimedChunks claims = newClaims();
        claims.addReleaseListener(new ClaimReleaseListener() {
            @Override
            public void chunkReleased(ChunkCoordinate chunk) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void clanReleased(UUID factionId) {
                throw new IllegalStateException("boom");
            }
        });
        claims.claimChunk(clan, 5, 5, WORLD, LOCAL, false);

        claims.unclaimChunk(5, 5, WORLD, LOCAL, false);
        claims.notifyClanReleased(clan);

        assertEquals(Collections.singletonList("5,5@local"), released);
        assertEquals(1, clans.size());
    }
}
