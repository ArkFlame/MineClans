package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.Test;

public class LongObjectMapTest {

    /** Returns {@code count} keys whose home slot is the same in a table of {@code capacity} slots. */
    private static List<Long> keysSharingHomeSlot(int capacity, int count) {
        List<Long> keys = new ArrayList<>();
        int target = LongObjectMap.hash(1L) & (capacity - 1);
        for (long k = 1; keys.size() < count; k++) {
            if ((LongObjectMap.hash(k) & (capacity - 1)) == target) {
                keys.add(k);
            }
        }
        return keys;
    }

    @Test
    public void putReturnsPreviousValueAndGetFindsIt() {
        LongObjectMap<String> map = new LongObjectMap<>();
        assertNull(map.put(42L, "a"));
        assertEquals("a", map.put(42L, "b"));
        assertEquals("b", map.get(42L));
        assertEquals(1, map.size());
        assertNull(map.get(43L));
    }

    @Test
    public void zeroNegativeAndExtremeKeysAreDistinct() {
        LongObjectMap<String> map = new LongObjectMap<>();
        long[] keys = {0L, -1L, 1L, Long.MIN_VALUE, Long.MAX_VALUE, 1L << 32, -(1L << 32)};
        for (int i = 0; i < keys.length; i++) {
            map.put(keys[i], "v" + i);
        }
        assertEquals(keys.length, map.size());
        for (int i = 0; i < keys.length; i++) {
            assertEquals("v" + i, map.get(keys[i]));
        }
    }

    @Test
    public void nullValuesAreRejected() {
        LongObjectMap<String> map = new LongObjectMap<>();
        try {
            map.put(1L, null);
            fail("null value must be rejected");
        } catch (NullPointerException expected) {
            assertEquals(0, map.size());
        }
    }

    @Test
    public void keysThatCollideInOneSlotStayReachable() {
        LongObjectMap<String> map = new LongObjectMap<>();
        // Five keys with the same home slot in the initial table (16 slots, grows above 8 entries).
        List<Long> colliding = keysSharingHomeSlot(16, 5);
        for (int i = 0; i < colliding.size(); i++) {
            map.put(colliding.get(i), "c" + i);
        }
        for (int i = 0; i < colliding.size(); i++) {
            assertEquals("c" + i, map.get(colliding.get(i)));
        }
    }

    @Test
    public void removingFromTheMiddleOfAClusterKeepsTheRest() {
        LongObjectMap<String> map = new LongObjectMap<>();
        List<Long> colliding = keysSharingHomeSlot(16, 5);
        for (Long k : colliding) {
            map.put(k, "v" + k);
        }
        // Remove the second and third entries of the probe chain, then the head, then check the rest.
        assertTrue(map.remove(colliding.get(1), "v" + colliding.get(1)));
        assertTrue(map.remove(colliding.get(2), "v" + colliding.get(2)));
        assertNull(map.get(colliding.get(1)));
        assertNull(map.get(colliding.get(2)));
        assertEquals("v" + colliding.get(0), map.get(colliding.get(0)));
        assertEquals("v" + colliding.get(3), map.get(colliding.get(3)));
        assertEquals("v" + colliding.get(4), map.get(colliding.get(4)));

        assertTrue(map.remove(colliding.get(0), "v" + colliding.get(0)));
        assertEquals("v" + colliding.get(3), map.get(colliding.get(3)));
        assertEquals("v" + colliding.get(4), map.get(colliding.get(4)));
        assertEquals(2, map.size());
    }

    @Test
    public void conditionalRemoveLeavesADifferentValueInPlace() {
        LongObjectMap<String> map = new LongObjectMap<>();
        map.put(7L, "current");
        assertFalse(map.remove(7L, "stale"));
        assertFalse(map.remove(8L, "current"));
        assertEquals("current", map.get(7L));
        assertTrue(map.remove(7L, "current"));
        assertNull(map.get(7L));
        assertTrue(map.isEmpty());
    }

    @Test
    public void resizeKeepsEveryEntryAndTheCount() {
        LongObjectMap<Integer> map = new LongObjectMap<>();
        int start = map.capacity();
        int n = 10_000;
        for (int i = 0; i < n; i++) {
            assertNull(map.put(i * 7919L - 5000L, i));
        }
        assertTrue("table should have grown from " + start, map.capacity() > start);
        assertEquals(n, map.size());
        for (int i = 0; i < n; i++) {
            assertEquals(Integer.valueOf(i), map.get(i * 7919L - 5000L));
        }
        int[] visited = new int[1];
        map.forEachValue(v -> visited[0]++);
        assertEquals(n, visited[0]);

        for (int i = 0; i < n; i++) {
            assertTrue(map.remove(i * 7919L - 5000L, Integer.valueOf(i)));
        }
        assertTrue(map.isEmpty());
        assertNull(map.get(0L));
    }

    @Test
    public void clearEmptiesTheMapAndItCanBeRefilled() {
        LongObjectMap<String> map = new LongObjectMap<>();
        for (long k = 0; k < 100; k++) {
            map.put(k, "x");
        }
        map.clear();
        assertTrue(map.isEmpty());
        assertNull(map.get(5L));
        map.put(5L, "y");
        assertEquals("y", map.get(5L));
    }

    /**
     * Random operations against java.util.HashMap as the oracle. Keys come from a small range, so probe clusters
     * form, collide, shift and resize constantly.
     */
    @Test
    public void randomOperationsMatchHashMap() {
        Random random = new Random(12345L);
        LongObjectMap<Integer> map = new LongObjectMap<>();
        Map<Long, Integer> oracle = new HashMap<>();
        for (int step = 0; step < 200_000; step++) {
            long key = random.nextInt(600) - 300;
            int action = random.nextInt(3);
            if (action == 0) {
                Integer expected = oracle.put(key, step);
                assertEquals(expected, map.put(key, step));
            } else if (action == 1) {
                // Every fifth remove names the current value (should succeed); the others name a value never stored.
                Integer current = oracle.get(key);
                Integer expectedArg = step % 5 == 0 ? current : Integer.valueOf(-1);
                boolean removedOracle = current != null && current.equals(expectedArg);
                boolean removed = map.remove(key, expectedArg);
                assertEquals(removedOracle, removed);
                if (removedOracle) {
                    oracle.remove(key);
                }
            } else {
                assertEquals(oracle.get(key), map.get(key));
            }
            if (step % 10_000 == 0) {
                assertEquals(oracle.size(), map.size());
            }
        }
        assertEquals(oracle.size(), map.size());
        for (Map.Entry<Long, Integer> entry : oracle.entrySet()) {
            assertEquals(entry.getValue(), map.get(entry.getKey()));
        }
    }
}
