package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.services.DisbandTombstones;

/**
 * Chunk claim changes are applied in memory at once and persisted afterwards through per-chunk lanes. These tests
 * drive the database side with latches and a recording store, so no real sleeps are needed.
 */
public class ClaimedChunksPersistenceTest {

    private static final long WAIT_MILLIS = TimeUnit.SECONDS.toMillis(5);
    private static final String LOCAL = "local";
    private static final String WORLD = "world";

    private ExecutorService pool;
    private DisbandTombstones tombstones;
    private RecordingStore store;
    private List<Throwable> warnings;
    /** Redis-style broadcasts in the order the host received them. */
    private List<String> publishes;
    private final AtomicReference<ClaimedChunks> claimsRef = new AtomicReference<>();

    @Before
    public void setUp() {
        pool = Executors.newFixedThreadPool(2);
        tombstones = new DisbandTombstones();
        store = new RecordingStore();
        warnings = Collections.synchronizedList(new ArrayList<Throwable>());
        publishes = Collections.synchronizedList(new ArrayList<String>());
    }

    /** The broadcast fires right after the in-memory change, before the row write runs, exactly once. */
    @Test
    public void broadcastFiresAfterMemoryChangeBeforeTheWriteAndOnce() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();
        List<String> publishedWhenWriting = Collections.synchronizedList(new ArrayList<String>());
        store.beforeWrite = op -> publishedWhenWriting.addAll(publishes);

        claims.claimChunk(clan, 7, 8, WORLD, LOCAL, true, null);
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        assertEquals(clan, claims.getChunkAt(7, 8, WORLD, LOCAL).getFactionId());

        assertEquals(Collections.singletonList("claim 7,8=" + clan), publishedWhenWriting);
        assertEquals(Collections.singletonList("claim 7,8=" + clan), publishes);
    }

    /** A failed write undoes the broadcast with one unclaim, and the in-memory rollback has already happened. */
    @Test
    public void failedWriteBroadcastsOneUndo() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();
        store.fail = op -> op.startsWith("claim 9,9=");

        claims.claimChunk(clan, 9, 9, WORLD, LOCAL, true, null);
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertNull(claims.getChunkAt(9, 9, WORLD, LOCAL));
        assertEquals(Arrays.asList("claim 9,9=" + clan, "unclaim 9,9"), publishes);
    }

    /** Unclaiming publishes one removal, and a failed delete publishes one restore. */
    @Test
    public void unclaimBroadcastsOnceAndRestoreOnFailure() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();
        claims.claimChunk(clan, 2, 2, WORLD, LOCAL, false, null);
        store.fail = op -> op.equals("unclaim 2,2");

        assertTrue(claims.unclaimChunk(2, 2, WORLD, LOCAL, true));
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertEquals(clan, claims.getChunkAt(2, 2, WORLD, LOCAL).getFactionId());
        assertEquals(Arrays.asList("unclaim 2,2", "claim 2,2=" + clan), publishes);
    }

    @After
    public void tearDown() {
        pool.shutdownNow();
    }

    private ClaimedChunks newClaims() {
        ClaimedChunks claims = new ClaimedChunks(store, true, new TestHost());
        claimsRef.set(claims);
        return claims;
    }

    /** Two quick claim, unclaim and re-claim of one chunk reach the store in the order they were made. */
    @Test
    public void claimUnclaimAndReclaimOfOneChunkPersistInOrder() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        store.beforeWrite = op -> {
            started.incrementAndGet();
            if (op.equals("claim 1,2=" + first)) {
                firstStarted.countDown();
                awaitQuietly(release);
            }
        };

        claims.claimChunk(first, 1, 2, WORLD, LOCAL, true, null);
        assertTrue(firstStarted.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        claims.unclaimChunk(1, 2, WORLD, LOCAL, true);
        claims.claimChunk(second, 1, 2, WORLD, LOCAL, true, null);

        assertEquals("later writes for the chunk must wait behind the first", 1, started.get());
        release.countDown();
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertEquals(Arrays.asList("claim 1,2=" + first, "unclaim 1,2", "claim 1,2=" + second), store.ops());
        assertEquals(second, claims.getClaimingFactionId(1, 2, WORLD, LOCAL));
    }

    /** A failed claim write is rolled back in memory and the player's callback runs exactly once. */
    @Test
    public void failedClaimWriteRollsBackTheClaimAndNotifiesOnce() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();
        store.fail = op -> op.startsWith("claim 3,4=");
        AtomicInteger notified = new AtomicInteger();
        List<Throwable> causes = Collections.synchronizedList(new ArrayList<Throwable>());

        claims.claimChunk(clan, 3, 4, WORLD, LOCAL, true, error -> {
            notified.incrementAndGet();
            causes.add(error);
        });
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertNull(claims.getChunkAt(3, 4, WORLD, LOCAL));
        assertEquals(1, notified.get());
        assertEquals(1, causes.size());
        assertTrue(causes.get(0) instanceof IllegalStateException);
        assertEquals(1, warnings.size());
        assertTrue(store.ops().isEmpty());
    }

    /** A failed claim must not undo a claim that another clan made on the same chunk after it. */
    @Test
    public void failedClaimDoesNotRollBackAClaimMadeAfterIt() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        CountDownLatch secondQueued = new CountDownLatch(1);
        store.fail = op -> op.equals("claim 5,5=" + first);
        store.beforeWrite = op -> {
            if (op.equals("claim 5,5=" + first)) {
                awaitQuietly(secondQueued);
            }
        };
        AtomicInteger firstNotified = new AtomicInteger();
        AtomicInteger secondNotified = new AtomicInteger();

        claims.claimChunk(first, 5, 5, WORLD, LOCAL, true, error -> firstNotified.incrementAndGet());
        claims.claimChunk(second, 5, 5, WORLD, LOCAL, true, error -> secondNotified.incrementAndGet());
        secondQueued.countDown();
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertEquals(second, claims.getClaimingFactionId(5, 5, WORLD, LOCAL));
        assertEquals(1, firstNotified.get());
        assertEquals(0, secondNotified.get());
        assertEquals(Arrays.asList("unclaim 5,5", "claim 5,5=" + second), store.ops());
    }

    /**
     * A claim queued before a disband mark is skipped when its turn comes: the in-memory claim is rolled back and the
     * player is told once. The earlier claim it replaced had already been unclaimed in the same lane.
     */
    @Test
    public void queuedWriteForADisbandingClanIsSkippedAndRolledBack() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID other = UUID.randomUUID();
        UUID clan = UUID.randomUUID();
        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        store.beforeWrite = op -> {
            if (op.equals("claim 5,5=" + other)) {
                holding.countDown();
                awaitQuietly(release);
            }
        };
        claims.claimChunk(other, 5, 5, WORLD, LOCAL, true, null);
        assertTrue(holding.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        AtomicInteger notified = new AtomicInteger();
        claims.claimChunk(clan, 5, 5, WORLD, LOCAL, true, error -> notified.incrementAndGet());
        tombstones.mark(clan);
        release.countDown();
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertEquals(1, notified.get());
        assertNull(claims.getChunkAt(5, 5, WORLD, LOCAL));
        assertEquals(Arrays.asList("claim 5,5=" + other, "unclaim 5,5"), store.ops());
    }

    /** A unclaim-all keeps an earlier claim of the same chunk in order: the claim is written before its delete. */
    @Test
    public void unclaimAllKeepsEarlierClaimOfTheSameChunkInOrder() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();

        claims.claimChunk(clan, 7, 7, WORLD, LOCAL, true, null);
        claims.unclaimAllChunks(clan);
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);

        assertEquals(Arrays.asList("claim 7,7=" + clan, "unclaim 7,7"), store.ops());
        assertEquals(0, claims.getClaimedChunkCount(clan));
    }

    /** The claim map is updated, and another caller can claim, while a row write is still running. */
    @Test
    public void lockIsNotHeldWhileTheRowWriteRuns() throws Exception {
        ClaimedChunks claims = newClaims();
        UUID clan = UUID.randomUUID();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean heldByWriter = new AtomicBoolean(true);
        store.beforeWrite = op -> {
            if (op.equals("claim 0,0=" + clan)) {
                heldByWriter.set(Thread.holdsLock(claimsRef.get()));
                writing.countDown();
                awaitQuietly(release);
            }
        };

        claims.claimChunk(clan, 0, 0, WORLD, LOCAL, true, null);
        assertTrue(writing.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));

        Thread other = new Thread(() -> claims.claimChunk(clan, 9, 9, WORLD, LOCAL, false, null));
        other.start();
        other.join(WAIT_MILLIS);
        assertFalse("another claim must not wait for the row write", other.isAlive());
        assertEquals(clan, claims.getClaimingFactionId(9, 9, WORLD, LOCAL));

        release.countDown();
        claims.whenPersisted().get(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        assertFalse(heldByWriter.get());
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs database writes on a real two-thread pool, the way production does, with no plugin present. */
    private final class TestHost implements ClaimedChunks.Host {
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
            return CompletableFuture.runAsync(write, pool);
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
            publishes.add(removed ? "unclaim " + chunkX + "," + chunkZ : "claim " + chunkX + "," + chunkZ + "=" + factionId);
        }

        @Override
        public void warn(String message, Throwable error) {
            warnings.add(error);
        }
    }

    /** Records every row write in order; hooks let a test hold or fail a specific write. */
    private static final class RecordingStore implements ClaimedChunks.Store {
        private final List<String> ops = Collections.synchronizedList(new ArrayList<String>());
        volatile Consumer<String> beforeWrite = op -> { };
        volatile Predicate<String> fail = op -> false;

        @Override
        public void claimChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName) {
            record("claim " + chunkX + "," + chunkZ + "=" + factionId);
        }

        @Override
        public void unclaimChunk(int chunkX, int chunkZ, String worldName, String serverName) {
            record("unclaim " + chunkX + "," + chunkZ);
        }

        @Override
        public Set<ChunkCoordinate> getClaimedChunks(UUID factionId) {
            return Collections.emptySet();
        }

        @Override
        public Map<UUID, Set<ChunkCoordinate>> getAllClaimedChunks() {
            return Collections.emptyMap();
        }

        private void record(String op) {
            beforeWrite.accept(op);
            if (fail.test(op)) {
                throw new IllegalStateException("write refused: " + op);
            }
            ops.add(op);
        }

        List<String> ops() {
            synchronized (ops) {
                return new ArrayList<>(ops);
            }
        }
    }
}
