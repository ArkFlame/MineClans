package com.arkflame.mineclans.hooks;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import com.arkflame.mineclans.enums.RelationType;

/**
 * Coalesces pending Dynmap marker edits by marker id, so a burst of claim changes becomes one
 * edit per marker per flush. Safe to call from any thread; the flush itself runs on the server's
 * main or global thread, which is where Dynmap's marker API must be used.
 */
final class DynmapMarkerBatch {

    /** One pending edit of one claim marker. Fields are merged by {@link #merge}. */
    static final class Change {
        final int x;
        final int z;
        final String world;
        final boolean remove;
        final UUID factionId;
        final RelationType relation;

        private Change(int x, int z, String world, boolean remove, UUID factionId, RelationType relation) {
            this.x = x;
            this.z = z;
            this.world = world;
            this.remove = remove;
            this.factionId = factionId;
            this.relation = relation;
        }

        static Change claim(int x, int z, String world, UUID factionId) {
            return new Change(x, z, world, false, factionId, null);
        }

        static Change style(int x, int z, String world, RelationType relation) {
            return new Change(x, z, world, false, null, relation);
        }

        static Change removal(int x, int z, String world) {
            return new Change(x, z, world, true, null, null);
        }

        /**
         * Combines an older pending edit with a newer one for the same marker. A removal sticks until
         * a newer claim re-creates the marker; a newer style keeps the older claim and removal state.
         */
        static Change merge(Change older, Change newer) {
            if (newer.remove) {
                return newer;
            }
            UUID faction = newer.factionId != null ? newer.factionId : (older.remove ? null : older.factionId);
            RelationType relation = newer.relation != null ? newer.relation : older.relation;
            boolean remove = older.remove && newer.factionId == null;
            return new Change(newer.x, newer.z, newer.world, remove, faction, relation);
        }
    }

    private final Map<String, Change> pending = new LinkedHashMap<>();
    private boolean flushScheduled;

    /**
     * Records a change. Returns true when the caller must schedule a flush, which happens only for
     * the first change after a flush so a burst schedules one flush.
     */
    synchronized boolean add(String markerId, Change change) {
        Change older = pending.get(markerId);
        pending.put(markerId, older == null ? change : Change.merge(older, change));
        if (flushScheduled) {
            return false;
        }
        flushScheduled = true;
        return true;
    }

    /** Returns the pending changes in arrival order and clears the batch. */
    synchronized Map<String, Change> drain() {
        Map<String, Change> snapshot = new LinkedHashMap<>(pending);
        pending.clear();
        flushScheduled = false;
        return snapshot;
    }

    /** Drops everything queued, for disable or reload. */
    synchronized void clear() {
        pending.clear();
        flushScheduled = false;
    }

    synchronized int size() {
        return pending.size();
    }
}
