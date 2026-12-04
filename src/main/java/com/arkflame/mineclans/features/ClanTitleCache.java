package com.arkflame.mineclans.features;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memory-only title state per clan. The placeholder and the info view read it on any thread. Loads run on the database
 * lane and are started at most once per clan: {@link #beginLoad} says whether the caller should start one, and
 * {@link #finishLoad} or {@link #abortLoad} ends it. A clan is "loaded" once a title (or no title) is known, so a
 * placeholder request never repeats the read. {@link #forget} drops a clan, for example when it is disbanded.
 */
public final class ClanTitleCache {
    private final Map<UUID, String> titles = new ConcurrentHashMap<>();
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    /** The cached title, or null when the clan has none or is not loaded yet. */
    public String get(UUID clanId) {
        return titles.get(clanId);
    }

    /** True only for the first caller while a clan is neither loaded nor already loading. */
    public boolean beginLoad(UUID clanId) {
        return !loaded.contains(clanId) && pending.add(clanId);
    }

    /** Ends a load with the title the clan holds (null for none). */
    public void finishLoad(UUID clanId, String title) {
        put(clanId, title);
        pending.remove(clanId);
    }

    /** Ends a load that failed, so a later request may try again. */
    public void abortLoad(UUID clanId) {
        pending.remove(clanId);
    }

    /** Sets the title directly, for example after a grant. Marks the clan as loaded. */
    public void put(UUID clanId, String title) {
        if (title == null) {
            titles.remove(clanId);
        } else {
            titles.put(clanId, title);
        }
        loaded.add(clanId);
    }

    /** Drops everything known about a clan. The next request loads it again. */
    public void forget(UUID clanId) {
        titles.remove(clanId);
        loaded.remove(clanId);
        pending.remove(clanId);
    }
}
