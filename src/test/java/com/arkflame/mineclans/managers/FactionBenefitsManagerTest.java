package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.entity.Player;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.DisbandTombstones;

/**
 * Rank-benefit eligibility and the chunk presence index, driven through the injected claim and profile seams.
 */
public class FactionBenefitsManagerTest {
    private static final String LOCAL = "local";
    private static final String WORLD = "world";

    private ClaimedChunks claims;
    private FactionBenefitsManager manager;
    private Faction clan;
    private Faction rival;
    private final UUID memberId = UUID.randomUUID();
    private final UUID outsiderId = UUID.randomUUID();
    private final UUID strangerId = UUID.randomUUID();

    @Before
    public void setUp() {
        claims = newClaims();
        clan = new Faction(UUID.randomUUID());
        clan.setMembers(new HashSet<>(Collections.singletonList(memberId)));
        rival = new Faction(UUID.randomUUID());
        rival.setMembers(new HashSet<>(Collections.singletonList(outsiderId)));
        manager = new FactionBenefitsManager(() -> claims, player -> null);
    }

    @Test
    public void playerWithoutFactionNeverGetsRankBenefits() {
        claims.claimChunk(clan.getId(), 0, 0, WORLD, LOCAL, false);
        assertFalse(manager.canUseRankBenefits((Faction) null, strangerId, WORLD, 0, 0));
        assertFalse(manager.canUseRankBenefits((Faction) null, memberId, WORLD, 0, 0));
    }

    @Test
    public void benefitsRequireTheirOwnClaim() {
        assertFalse("unclaimed chunk", manager.canUseRankBenefits(clan, memberId, WORLD, 0, 0));
        claims.claimChunk(rival.getId(), 0, 0, WORLD, LOCAL, false);
        assertFalse("rival claim", manager.canUseRankBenefits(clan, memberId, WORLD, 0, 0));
        claims.claimChunk(clan.getId(), 0, 0, WORLD, LOCAL, false);
        assertTrue("own claim, alone", manager.canUseRankBenefits(clan, memberId, WORLD, 0, 0));
    }

    @Test
    public void claimInAnotherWorldDoesNotCount() {
        claims.claimChunk(clan.getId(), 0, 0, WORLD, LOCAL, false);
        assertFalse(manager.canUseRankBenefits(clan, memberId, "nether", 0, 0));
    }

    @Test
    public void aNonMemberInTheSameChunkBlocksBenefits() {
        claims.claimChunk(clan.getId(), 2, 2, WORLD, LOCAL, false);
        manager.setChunk(WORLD, 2, 2, memberId);
        manager.setChunk(WORLD, 2, 2, strangerId);
        assertFalse(manager.canUseRankBenefits(clan, memberId, WORLD, 2, 2));
    }

    @Test
    public void aMemberInTheSameChunkDoesNotBlockBenefits() {
        claims.claimChunk(clan.getId(), 2, 2, WORLD, LOCAL, false);
        UUID otherMember = UUID.randomUUID();
        clan.setMembers(new HashSet<>(Arrays.asList(memberId, otherMember)));
        manager.setChunk(WORLD, 2, 2, memberId);
        manager.setChunk(WORLD, 2, 2, otherMember);
        assertTrue(manager.canUseRankBenefits(clan, memberId, WORLD, 2, 2));
    }

    @Test
    public void strangersInAdjacentChunksBlockButTwoChunksAwayDoesNot() {
        claims.claimChunk(clan.getId(), 5, 5, WORLD, LOCAL, false);
        manager.setChunk(WORLD, 6, 4, strangerId);
        assertFalse("diagonal neighbour is inside radius 1", manager.canUseRankBenefits(clan, memberId, WORLD, 5, 5));
        manager.setChunk(WORLD, 7, 5, strangerId); // moves the stranger two chunks east
        assertTrue("two chunks away is outside radius 1", manager.canUseRankBenefits(clan, memberId, WORLD, 5, 5));
    }

    @Test
    public void chunkIndexTracksOneChunkPerPlayerAndMovesThem() {
        manager.setChunk(WORLD, 1, 1, memberId);
        assertEquals(1, manager.getPlayersInChunk(WORLD, 1, 1).size());
        manager.setChunk(WORLD, 3, 3, memberId);
        assertTrue(manager.getPlayersInChunk(WORLD, 1, 1).isEmpty());
        assertEquals(Collections.singleton(memberId), new HashSet<>(manager.getPlayersInChunk(WORLD, 3, 3)));
    }

    @Test
    public void negativeChunkCoordinatesDoNotCollide() {
        manager.setChunk(WORLD, -1, 0, memberId);
        manager.setChunk(WORLD, 0, -1, strangerId);
        assertEquals(Collections.singleton(memberId), new HashSet<>(manager.getPlayersInChunk(WORLD, -1, 0)));
        assertEquals(Collections.singleton(strangerId), new HashSet<>(manager.getPlayersInChunk(WORLD, 0, -1)));
    }

    @Test
    public void nearbyLookupRespectsRadiusAndWorld() {
        manager.setChunk(WORLD, 10, 10, memberId);
        manager.setChunk(WORLD, 12, 10, strangerId);
        assertEquals(Collections.singleton(memberId), new HashSet<>(manager.getNearbyPlayers(WORLD, 10, 10, 1)));
        assertEquals(new HashSet<>(java.util.Arrays.asList(memberId, strangerId)),
                new HashSet<>(manager.getNearbyPlayers(WORLD, 10, 10, 2)));
        assertTrue(manager.getNearbyPlayers("nether", 10, 10, 2).isEmpty());
    }

    @Test
    public void removingLastPlayerPrunesTheIndex() {
        manager.setChunk(WORLD, 4, 4, memberId);
        Player leaving = (Player) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { Player.class }, (proxy, method, args) -> {
                    if (method.getName().equals("getUniqueId")) {
                        return memberId;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        manager.setChunk(leaving, null);
        assertTrue(manager.getNearbyPlayers(WORLD, 4, 4, 3).isEmpty());
        manager.setChunk(WORLD, 4, 4, memberId);
        manager.clear();
        assertTrue(manager.getPlayersInChunk(WORLD, 4, 4).isEmpty());
    }

    /**
     * Players moving between two chunks from several threads must leave the index consistent: every player is
     * indexed in exactly the chunk they last moved to, and no player is lost by a prune racing an add.
     */
    @Test
    public void concurrentMovesKeepTheChunkIndexConsistent() throws Exception {
        final int players = 4;
        final int moves = 3000;
        UUID[] ids = new UUID[players];
        for (int i = 0; i < players; i++) {
            ids[i] = UUID.randomUUID();
        }
        Thread[] threads = new Thread[players];
        final Throwable[] failure = new Throwable[1];
        for (int i = 0; i < players; i++) {
            final UUID id = ids[i];
            threads[i] = new Thread(() -> {
                try {
                    for (int m = 0; m < moves; m++) {
                        manager.setChunk(WORLD, m % 2, 0, id);
                    }
                } catch (Throwable t) {
                    failure[0] = t;
                }
            });
            threads[i].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertTrue(failure[0] == null);
        // Last move was m = moves - 1, which is odd, so everyone ends in chunk (1, 0).
        assertEquals(players, manager.getPlayersInChunk(WORLD, 1, 0).size());
        assertTrue(manager.getPlayersInChunk(WORLD, 0, 0).isEmpty());
    }

    private static ClaimedChunks newClaims() {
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
        return new ClaimedChunks(store, false, host);
    }
}
