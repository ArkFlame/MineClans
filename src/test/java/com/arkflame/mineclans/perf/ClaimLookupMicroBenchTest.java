package com.arkflame.mineclans.perf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.util.UUID;
import java.util.function.IntToLongFunction;

import org.junit.Test;

import com.arkflame.mineclans.claims.WorldChunkMap;
import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Claim lookup used by block, piston and move checks. A 32 x 32 claimed block is loaded and 100k lookups are
 * timed, half hits and half misses.
 *
 * <p>The innermost index is a primitive-keyed {@link LongObjectMap}, so a steady-state lookup allocates nothing. The
 * ceiling is 4 bytes per lookup: the counter is exact per thread, so this only leaves room for JIT noise. Before the
 * primitive index the inner {@code Map<Long, ChunkCoordinate>} boxed the key and cost about 51 bytes per lookup.
 */
public class ClaimLookupMicroBenchTest {
    private static final String WORLD = "world";
    private static final String SERVER = "server";
    private static final long MAX_BYTES_PER_LOOKUP = 4L;

    @Test
    public void claimLookupIsConstantTimeAndAllocatesAtMostTheBoxedKey() {
        WorldChunkMap map = new WorldChunkMap();
        UUID faction = UUID.randomUUID();
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                map.addChunk(new ChunkCoordinate(faction, x, z, WORLD, SERVER, null));
            }
        }
        assertEquals(1024, map.getTotalChunkCount());
        assertNotNull(map.getChunk(5, 7, WORLD, SERVER));
        assertEquals(null, map.getChunk(40, 7, WORLD, SERVER));

        // Hits run on x in [0, 32); misses on x in [32, 64) so the same code path is taken with both outcomes.
        IntToLongFunction lookup = i -> {
            int x = i & 63;
            int z = (i >> 6) & 31;
            return map.getChunk(x, z, WORLD, SERVER) == null ? 0L : 1L;
        };

        long elapsed = MicroBench.timeNanos(lookup);
        assertTrue("100k claim lookups took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);

        long bytes = MicroBench.allocatedBytes(lookup);
        assumeTrue("per-thread allocation counters unavailable", bytes >= 0);
        assertTrue("claim lookup allocated " + bytes + " bytes over 100k calls, above "
                + MAX_BYTES_PER_LOOKUP + " per lookup", bytes <= MAX_BYTES_PER_LOOKUP * MicroBench.OPS);
    }
}
