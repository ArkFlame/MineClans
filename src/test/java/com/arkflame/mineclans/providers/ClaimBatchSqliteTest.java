package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimFillRules;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.DisbandTombstones;

/**
 * {@code /f claim fill} batch claims on a real SQLite database: the whole set is written in one transaction, nothing
 * is cached unless that transaction commits, and an injected database failure leaves no claim behind.
 */
public class ClaimBatchSqliteTest {
    private static final Logger LOGGER = Logger.getLogger("MineClansTest");
    private static final String LOCAL = "local";
    private static final String WORLD = "world";

    private DatabaseExecutor executor;
    private File dir;
    private DatabaseProvider provider;
    private DisbandTombstones tombstones;
    private List<Throwable> warnings;

    @Before
    public void setUp() {
        dir = new File("target/claim-batch-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
        tombstones = new DisbandTombstones();
        warnings = Collections.synchronizedList(new ArrayList<Throwable>());
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
        }
        executor.shutdown();
        for (File file : dir.listFiles()) {
            file.delete();
        }
        dir.delete();
    }

    @Test
    public void batchWritesEveryChunkAndCachesThemAll() {
        ClaimedChunks claims = newClaims(provider.getClaimedChunksDAO());
        UUID clan = insertFaction();

        assertEquals(ClaimedChunks.BatchOutcome.OK, claims.claimBatch(clan, cells(1, 1, 1, 2, 2, 1), WORLD, true));

        assertEquals(3, provider.getClaimedChunksDAO().getClaimedChunks(clan).size());
        assertEquals(3, claims.getClaimedChunkCount(clan));
        assertEquals(clan, claims.getChunkAt(1, 2, WORLD, LOCAL).getFactionId());
    }

    /** One chunk the database already owns refuses the whole batch: no row and no cache entry for the others. */
    @Test
    public void databaseOwnedChunkRefusesTheWholeBatch() {
        UUID other = insertFaction();
        UUID clan = insertFaction();
        provider.getClaimedChunksDAO().claimChunk(other, 2, 1, WORLD, LOCAL);
        // Not loaded: the cache does not know about (2,1), so only the database transaction can refuse the batch.
        ClaimedChunks claims = newClaims(provider.getClaimedChunksDAO(), false);

        assertEquals(ClaimedChunks.BatchOutcome.TAKEN, claims.claimBatch(clan, cells(1, 1, 2, 1, 3, 1), WORLD, true));

        assertEquals(0, provider.getClaimedChunksDAO().getClaimedChunks(clan).size());
        assertEquals(1, provider.getClaimedChunksDAO().getClaimedChunks(other).size());
        assertNull(claims.getChunkAt(1, 1, WORLD, LOCAL));
        assertEquals(0, claims.getClaimedChunkCount(clan));
    }

    /** Injected failure: the provider is closed, so the transaction cannot run. Nothing is cached and nothing is kept. */
    @Test
    public void injectedDatabaseFailureCachesNothing() {
        ClaimedChunks claims = newClaims(provider.getClaimedChunksDAO());
        UUID clan = insertFaction();
        provider.close();

        assertEquals(ClaimedChunks.BatchOutcome.FAILED, claims.claimBatch(clan, cells(4, 4, 4, 5), WORLD, true));

        assertNull(claims.getChunkAt(4, 4, WORLD, LOCAL));
        assertNull(claims.getChunkAt(4, 5, WORLD, LOCAL));
        assertEquals(0, claims.getClaimedChunkCount(clan));
        assertEquals(1, warnings.size());
        provider = null;
    }

    /** A second batch for chunks held by a running batch is refused, and the first batch still succeeds. */
    @Test
    public void overlappingBatchIsBusyWhileTheFirstIsWriting() {
        final UUID clan = insertFaction();
        final ClaimedChunks[] holder = new ClaimedChunks[1];
        final ClaimedChunks.BatchOutcome[] nested = new ClaimedChunks.BatchOutcome[1];
        final ClaimedChunksDAOProxy dao = new ClaimedChunksDAOProxy(provider.getClaimedChunksDAO()) {
            @Override
            public boolean claimChunksIfFree(UUID factionId, List<ClaimFillRules.Cell> cells, String worldName,
                    String serverName) {
                nested[0] = holder[0].claimBatch(factionId, cells, worldName, true);
                return super.claimChunksIfFree(factionId, cells, worldName, serverName);
            }
        };
        holder[0] = newClaims(dao);

        assertEquals(ClaimedChunks.BatchOutcome.OK, holder[0].claimBatch(clan, cells(7, 7, 7, 8), WORLD, true));
        assertEquals(ClaimedChunks.BatchOutcome.BUSY, nested[0]);
        assertEquals(2, holder[0].getClaimedChunkCount(clan));
    }

    /** Claims reference their clan (foreign key), so each test inserts the clan row first, as the server would. */
    private UUID insertFaction() {
        UUID id = UUID.randomUUID();
        Faction faction = new Faction(id, UUID.randomUUID(), "clan" + id.toString().substring(0, 8), "Clan");
        faction.setBalance(0);
        provider.getFactionDAO().insertOrUpdateFaction(faction);
        return id;
    }

    private ClaimedChunks newClaims(ClaimedChunks.Store store) {
        return newClaims(store, true);
    }

    private ClaimedChunks newClaims(ClaimedChunks.Store store, boolean loadNow) {
        return new ClaimedChunks(store, loadNow, new ClaimedChunks.Host() {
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
                warnings.add(error);
            }
        });
    }

    private static List<ClaimFillRules.Cell> cells(int... xz) {
        List<ClaimFillRules.Cell> out = new ArrayList<>();
        for (int i = 0; i < xz.length; i += 2) {
            out.add(new ClaimFillRules.Cell(xz[i], xz[i + 1]));
        }
        return out;
    }

    /** Forwards every call to the real DAO; subclasses override only the batch method they need to observe. */
    private static class ClaimedChunksDAOProxy implements ClaimedChunks.Store {
        private final ClaimedChunks.Store delegate;

        ClaimedChunksDAOProxy(ClaimedChunks.Store delegate) {
            this.delegate = delegate;
        }

        @Override
        public void claimChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName) {
            delegate.claimChunk(factionId, chunkX, chunkZ, worldName, serverName);
        }

        @Override
        public void unclaimChunk(int chunkX, int chunkZ, String worldName, String serverName) {
            delegate.unclaimChunk(chunkX, chunkZ, worldName, serverName);
        }

        @Override
        public boolean claimChunksIfFree(UUID factionId, List<ClaimFillRules.Cell> cells, String worldName,
                String serverName) {
            return delegate.claimChunksIfFree(factionId, cells, worldName, serverName);
        }

        @Override
        public Set<ChunkCoordinate> getClaimedChunks(UUID factionId) {
            return delegate.getClaimedChunks(factionId);
        }

        @Override
        public Map<UUID, Set<ChunkCoordinate>> getAllClaimedChunks() {
            return delegate.getAllClaimedChunks();
        }
    }
}
