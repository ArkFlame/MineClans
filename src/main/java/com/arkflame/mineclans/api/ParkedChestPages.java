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
 * Chest pages whose save failed after every retry. The edit is kept here in memory instead of being dropped, and
 * {@link ClanChestOps} submits them again on the next chest activity (open, edit start, edit end, or the close
 * edits stage at shutdown). A page is held at most once per clan and page number: a newer edit replaces the held
 * copy, and a successful save removes only the copy it wrote.
 *
 * <p>Held pages are not persisted. A restart before a retry succeeds loses them, which is why the caller logs
 * the first park loudly.
 *
 * <p>No Bukkit or database types: the rules are testable with plain values.
 */
final class ParkedChestPages {

    /**
     * One held page: the clan, the page number, the exact data that failed to save, and the faction object the
     * retry must publish to other servers once it is written.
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

    private final Map<Key, Entry> held = new HashMap<>();

    /** Pages with a retry already queued, so repeated chest activity does not queue the same page again. */
    private final Set<Key> retrying = new HashSet<>();

    /** Returns true when the caller should submit a retry for this page; false when one is already queued. */
    synchronized boolean beginRetry(UUID clan, int page) {
        return retrying.add(new Key(clan, page));
    }

    /** Called when a queued retry has settled, whatever its outcome. */
    synchronized void endRetry(UUID clan, int page) {
        retrying.remove(new Key(clan, page));
    }

    /** Holds a page whose save failed. A later park for the same clan and page replaces it. */
    synchronized void park(Faction faction, int page, String data) {
        held.put(new Key(faction.getId(), page), new Entry(faction, page, data));
    }

    /** Drops a held copy because a newer edit for the same page is being saved now. */
    synchronized void supersede(UUID clan, int page) {
        held.remove(new Key(clan, page));
    }

    /** Removes the held copy only if it still holds exactly the data that was written. */
    synchronized void saved(UUID clan, int page, String data) {
        Key key = new Key(clan, page);
        Entry entry = held.get(key);
        if (entry != null && entry.data.equals(data)) held.remove(key);
    }

    /** A copy of every held page, safe to iterate while others park or save. */
    synchronized List<Entry> snapshot() {
        return new ArrayList<>(held.values());
    }

    synchronized boolean isEmpty() {
        return held.isEmpty();
    }
}
