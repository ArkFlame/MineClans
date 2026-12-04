package com.arkflame.mineclans.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.arkflame.mineclans.models.Faction;

/**
 * Chest pages whose save failed after every retry. The edit is kept here instead of being dropped, and
 * {@link ClanChestOps} submits them again on the next chest activity (open, edit start, edit end, or the close
 * edits stage at shutdown). A page is held at most once per clan and page number: a newer edit replaces the held
 * copy, and a successful save removes only the copy it wrote.
 *
 * <p>Every held page is also written through a {@link Store} (the {@code chest_parked} table), so a restart before
 * a retry succeeds reloads it with {@link #loadPersisted()}. The store is called outside this object's lock, so a
 * slow database never blocks chest activity on the main thread.
 *
 * <p>No Bukkit or database types: the rules are testable with plain values.
 */
final class ParkedChestPages {

    /** Durable copy of the held pages. Implementations may throw; the in-memory copy is kept either way. */
    interface Store {
        /** Keeps no copy at all; used when no database is attached. */
        Store NONE = new Store() {
            @Override
            public void save(UUID clan, int page, String data) {
            }

            @Override
            public void delete(UUID clan, int page) {
            }

            @Override
            public List<Stored> loadAll() {
                return new ArrayList<>();
            }
        };

        void save(UUID clan, int page, String data) throws Exception;

        void delete(UUID clan, int page) throws Exception;

        List<Stored> loadAll() throws Exception;
    }

    /** One page as read back from the store. */
    static final class Stored {
        final UUID clan;
        final int page;
        final String data;

        Stored(UUID clan, int page, String data) {
            this.clan = clan;
            this.page = page;
            this.data = data;
        }
    }

    /**
     * One held page: the clan, the page number, the exact data that failed to save, and the faction object the
     * retry must publish to other servers once it is written. The faction is null for a page reloaded after a
     * restart; the caller looks it up when the retry is queued.
     */
    static final class Entry {
        final UUID clan;
        final int page;
        final String data;
        final Faction faction;

        Entry(Faction faction, int page, String data) {
            this.clan = faction.getId();
            this.page = page;
            this.data = data;
            this.faction = faction;
        }

        Entry(UUID clan, int page, String data) {
            this.clan = clan;
            this.page = page;
            this.data = data;
            this.faction = null;
        }
    }

    private static final class Key {
        final UUID clan;
        final int page;

        Key(UUID clan, int page) {
            this.clan = clan;
            this.page = page;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key)) return false;
            Key key = (Key) other;
            return page == key.page && clan.equals(key.clan);
        }

        @Override
        public int hashCode() {
            return Objects.hash(clan, page);
        }
    }

    private final Store store;
    private final Map<Key, Entry> held = new HashMap<>();

    /** Pages with a retry already queued, so repeated chest activity does not queue the same page again. */
    private final Set<Key> retrying = new HashSet<>();

    ParkedChestPages() {
        this(Store.NONE);
    }

    ParkedChestPages(Store store) {
        this.store = store;
    }

    /** Returns true when the caller should submit a retry for this page; false when one is already queued. */
    synchronized boolean beginRetry(UUID clan, int page) {
        return retrying.add(new Key(clan, page));
    }

    /** Called when a queued retry has settled, whatever its outcome. */
    synchronized void endRetry(UUID clan, int page) {
        retrying.remove(new Key(clan, page));
    }

    /**
     * Holds a page whose save failed, then writes it through the store. A later park for the same clan and page
     * replaces both copies. Returns false when the store could not write it; the page is still held in memory.
     */
    boolean park(Faction faction, int page, String data) {
        synchronized (this) {
            held.put(new Key(faction.getId(), page), new Entry(faction, page, data));
        }
        try {
            store.save(faction.getId(), page, data);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Drops a held copy because a newer edit for the same page is being saved now. The stored row stays. */
    synchronized void supersede(UUID clan, int page) {
        held.remove(new Key(clan, page));
    }

    /**
     * Records that a save of {@code data} for this page has settled as written or as discarded. The held copy is
     * removed when it is that same data, or when no copy is held any more. Returns true when the caller must also
     * delete the stored row: a newer held copy keeps its row, anything else makes the row stale.
     */
    boolean saved(UUID clan, int page, String data) {
        synchronized (this) {
            Key key = new Key(clan, page);
            Entry entry = held.get(key);
            if (entry != null) {
                if (!entry.data.equals(data)) return false;
                held.remove(key);
            }
        }
        try {
            store.delete(clan, page);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Reloads the pages the store kept across a restart. A copy already held in memory is newer and wins. Runs
     * the store read outside the lock; throws when the store cannot be read.
     */
    void loadPersisted() throws Exception {
        List<Stored> rows = store.loadAll();
        synchronized (this) {
            for (Stored row : rows) {
                held.putIfAbsent(new Key(row.clan, row.page), new Entry(row.clan, row.page, row.data));
            }
        }
    }

    /** A copy of every held page, safe to iterate while others park or save. */
    synchronized List<Entry> snapshot() {
        return new ArrayList<>(held.values());
    }

    synchronized boolean isEmpty() {
        return held.isEmpty();
    }
}
