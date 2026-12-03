package com.arkflame.mineclans.claims;

import java.util.function.Consumer;

/**
 * Open-addressing hash map from primitive {@code long} keys to non-null values, with linear probing and
 * backward-shift deletion. Lookups and inserts never box the key.
 *
 * <p>Not thread-safe. {@link WorldChunkMap} guards it with its read/write lock. The table is kept at most half full,
 * so every probe sequence reaches an empty slot.
 */
final class LongObjectMap<V> {
    private static final int INITIAL_CAPACITY = 16;

    private long[] keys;
    private Object[] values;
    private int size;

    LongObjectMap() {
        allocate(INITIAL_CAPACITY);
    }

    /** Mixes the key bits (murmur3 finaliser) so packed chunk coordinates spread across the table. */
    static int hash(long key) {
        long h = key;
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return (int) h;
    }

    int size() {
        return size;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int capacity() {
        return values.length;
    }

    void clear() {
        allocate(INITIAL_CAPACITY);
    }

    @SuppressWarnings("unchecked")
    V get(long key) {
        Object[] vals = values;
        long[] ks = keys;
        int mask = vals.length - 1;
        int i = hash(key) & mask;
        while (true) {
            Object v = vals[i];
            if (v == null) {
                return null;
            }
            if (ks[i] == key) {
                return (V) v;
            }
            i = (i + 1) & mask;
        }
    }

    /**
     * Stores {@code value} under {@code key}.
     *
     * @return the previous value for the key, or null when there was none
     */
    @SuppressWarnings("unchecked")
    V put(long key, V value) {
        if (value == null) {
            throw new NullPointerException("LongObjectMap does not store null values");
        }
        int i = findSlot(key);
        if (i >= 0) {
            V previous = (V) values[i];
            values[i] = value;
            return previous;
        }
        if (size + 1 > values.length / 2) {
            grow();
        }
        insertNew(key, value);
        size++;
        return null;
    }

    /** Removes the key when it maps to {@code expected} (by {@code equals}). Returns true when it was removed. */
    boolean remove(long key, Object expected) {
        int i = findSlot(key);
        if (i < 0 || !values[i].equals(expected)) {
            return false;
        }
        removeAt(i);
        return true;
    }

    /** Calls {@code action} for every value. Order is unspecified. The map must not be modified meanwhile. */
    @SuppressWarnings("unchecked")
    void forEachValue(Consumer<? super V> action) {
        Object[] vals = values;
        for (Object v : vals) {
            if (v != null) {
                action.accept((V) v);
            }
        }
    }

    /** Table slot holding {@code key}, or -1 when absent. */
    private int findSlot(long key) {
        Object[] vals = values;
        long[] ks = keys;
        int mask = vals.length - 1;
        int i = hash(key) & mask;
        while (true) {
            if (vals[i] == null) {
                return -1;
            }
            if (ks[i] == key) {
                return i;
            }
            i = (i + 1) & mask;
        }
    }

    /** Places a key known to be absent into the first empty slot of its probe sequence. */
    private void insertNew(long key, Object value) {
        int mask = values.length - 1;
        int i = hash(key) & mask;
        while (values[i] != null) {
            i = (i + 1) & mask;
        }
        keys[i] = key;
        values[i] = value;
    }

    /** Empties slot {@code hole} and shifts later entries of the same cluster back so probes still find them. */
    private void removeAt(int slot) {
        int mask = values.length - 1;
        int hole = slot;
        int j = (hole + 1) & mask;
        while (values[j] != null) {
            int home = hash(keys[j]) & mask;
            // The entry at j may move into the hole only if the hole lies on its probe path, i.e. between its home
            // slot and j (cyclically).
            if (((j - home) & mask) >= ((j - hole) & mask)) {
                keys[hole] = keys[j];
                values[hole] = values[j];
                hole = j;
            }
            j = (j + 1) & mask;
        }
        values[hole] = null;
        keys[hole] = 0L;
        size--;
    }

    private void grow() {
        long[] oldKeys = keys;
        Object[] oldValues = values;
        int oldSize = size;
        allocate(oldValues.length * 2);
        for (int i = 0; i < oldValues.length; i++) {
            if (oldValues[i] != null) {
                insertNew(oldKeys[i], oldValues[i]);
            }
        }
        size = oldSize;
    }

    private void allocate(int capacity) {
        keys = new long[capacity];
        values = new Object[capacity];
        size = 0;
    }
}
