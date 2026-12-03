package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Real threads against one {@link WorldChunkMap}: writers add and remove chunks in disjoint coordinate ranges of the
 * same world while readers look up random coordinates. Every await is bounded, so a deadlock fails the test instead
 * of hanging the build.
 */
public class WorldChunkMapConcurrencyTest {
    private static final String WORLD = "world";
    private static final String SERVER = "server";
    private static final long AWAIT_SECONDS = 30L;
    private static final int WRITERS = 2;
    private static final int READERS = 4;
    private static final int CHUNKS_PER_WRITER = 600;
    private static final int ROUNDS = 40;

    @Test
    public void readersNeverSeeATornOrWrongChunkWhileWritersResize() throws Exception {
        final WorldChunkMap map = new WorldChunkMap();
        final UUID faction = UUID.randomUUID();
        final AtomicReference<String> problem = new AtomicReference<>();
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicBoolean writing = new AtomicBoolean(true);
        ExecutorService pool = Executors.newFixedThreadPool(WRITERS + READERS);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int w = 0; w < WRITERS; w++) {
                final int base = w * 10_000;
                futures.add(pool.submit((Callable<Void>) () -> {
                    awaitStart(start);
                    try {
                        for (int round = 0; round < ROUNDS; round++) {
                            List<ChunkCoordinate> mine = new ArrayList<>();
                            for (int i = 0; i < CHUNKS_PER_WRITER; i++) {
                                ChunkCoordinate c = new ChunkCoordinate(faction, base + i, -i, WORLD, SERVER, null);
                                mine.add(c);
                                map.addChunk(c);
                                ChunkCoordinate seen = map.getChunk(c.getX(), c.getZ(), WORLD, SERVER);
                                if (seen != c) {
                                    problem.compareAndSet(null, "writer " + base + " did not read back its own chunk");
                                }
                            }
                            // Remove in a different order from the insert order to exercise cluster shifting.
                            for (int i = mine.size() - 1; i >= 0; i -= 2) {
                                if (!map.removeChunk(mine.get(i))) {
                                    problem.compareAndSet(null, "remove of a present chunk returned false");
                                }
                            }
                            for (int i = mine.size() - 2; i >= 0; i -= 2) {
                                if (!map.removeChunk(mine.get(i))) {
                                    problem.compareAndSet(null, "remove of a present chunk returned false");
                                }
                            }
                        }
                    } finally {
                        writing.set(false);
                    }
                    return null;
                }));
            }
            for (int r = 0; r < READERS; r++) {
                final long seed = 1000L + r;
                futures.add(pool.submit((Callable<Void>) () -> {
                    awaitStart(start);
                    Random random = new Random(seed);
                    while (writing.get()) {
                        // Covers both writer ranges (x in [0, 600) and [10000, 10600)) and the gaps between them.
                        int x = random.nextInt(10_000 + CHUNKS_PER_WRITER);
                        int z = -random.nextInt(CHUNKS_PER_WRITER);
                        ChunkCoordinate found = map.getChunk(x, z, WORLD, SERVER);
                        if (found != null && (found.getX() != x || found.getZ() != z
                                || !WORLD.equals(found.getWorldName()) || !SERVER.equals(found.getServerName()))) {
                            problem.compareAndSet(null, "lookup (" + x + "," + z + ") returned chunk ("
                                    + found.getX() + "," + found.getZ() + ")");
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(AWAIT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            assertTrue("pool did not stop", pool.awaitTermination(AWAIT_SECONDS, TimeUnit.SECONDS));
        }

        assertNull(problem.get(), problem.get());
        assertEquals(0, map.getTotalChunkCount());
        assertEquals(0, map.getChunksInWorld(WORLD, SERVER).size());
    }

    @Test
    public void concurrentReadersSeeStableCountsWhileOneWriterRefills() throws Exception {
        final WorldChunkMap map = new WorldChunkMap();
        final UUID faction = UUID.randomUUID();
        List<ChunkCoordinate> stable = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            ChunkCoordinate c = new ChunkCoordinate(faction, i, 0, WORLD, SERVER, null);
            stable.add(c);
            map.addChunk(c);
        }
        final AtomicReference<String> problem = new AtomicReference<>();
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(1 + READERS);
        try {
            List<Future<?>> futures = new ArrayList<>();
            futures.add(pool.submit((Callable<Void>) () -> {
                awaitStart(start);
                // Churn an unrelated range so the table keeps growing and rehashing under the readers.
                for (int round = 0; round < 30; round++) {
                    List<ChunkCoordinate> churn = new ArrayList<>();
                    for (int i = 0; i < 500; i++) {
                        ChunkCoordinate c = new ChunkCoordinate(faction, 5_000 + i, 9_000 + round, WORLD, SERVER, null);
                        churn.add(c);
                        map.addChunk(c);
                    }
                    for (ChunkCoordinate c : churn) {
                        map.removeChunk(c);
                    }
                }
                return null;
            }));
            for (int r = 0; r < READERS; r++) {
                futures.add(pool.submit((Callable<Void>) () -> {
                    awaitStart(start);
                    for (int pass = 0; pass < 200; pass++) {
                        for (ChunkCoordinate c : stable) {
                            ChunkCoordinate found = map.getChunk(c.getX(), c.getZ(), WORLD, SERVER);
                            if (found != c) {
                                problem.compareAndSet(null, "stable chunk " + c.getX() + " went missing");
                                return null;
                            }
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(AWAIT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            assertTrue("pool did not stop", pool.awaitTermination(AWAIT_SECONDS, TimeUnit.SECONDS));
        }

        assertNull(problem.get(), problem.get());
        assertEquals(stable.size(), map.getTotalChunkCount());
        assertEquals(stable.size(), map.getChunksInWorld(WORLD, SERVER).size());
    }

    /** Bounded wait for the shared start gate; a missed gate fails the task instead of hanging it. */
    private static void awaitStart(CountDownLatch start) throws InterruptedException {
        if (!start.await(AWAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("start gate not opened within " + AWAIT_SECONDS + " s");
        }
    }
}
