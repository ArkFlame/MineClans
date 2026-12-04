package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.arkflame.mineclans.claims.ClaimTrustRules;
import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;

/**
 * In-memory copy of each clan's trust list, loaded from the database one clan at a time.
 *
 * <p>Two locks keep the rules simple. {@code writes} serialises every database call and the decision that goes with
 * it, so two moderators cannot both pass the limit. {@code lock} guards the map and the sets and is held only for
 * short in-memory reads, so the event thread never waits on a database call. The event thread calls
 * {@link #cachedTrust}, which returns null while a clan's list is not loaded yet.
 */
public final class ClaimTrustCache {

    /** Database access, implemented by {@code ClaimTrustDAO} in production and an in-memory fake in tests. */
    public interface Store {
        Set<UUID> load(UUID clanId);

        void add(UUID clanId, UUID playerId);

        int remove(UUID clanId, UUID playerId);

        void deleteByPlayer(UUID playerId);
    }

    private final Store store;
    private final Object writes = new Object();
    private final Object lock = new Object();
    private final Map<UUID, Set<UUID>> trustedByClan = new HashMap<>();

    public ClaimTrustCache(Store store) {
        this.store = store;
    }

    /**
     * Whether the player is trusted by the clan's claims: true or false once the clan's list is loaded, null while it
     * is not (the caller should {@link #load} off the event thread and deny for now). Never touches the database.
     */
    public Boolean cachedTrust(UUID playerId, UUID clanId) {
        synchronized (lock) {
            Set<UUID> trusted = trustedByClan.get(clanId);
            return trusted == null ? null : trusted.contains(playerId);
        }
    }

    /** True once the clan's list is in memory. */
    public boolean isLoaded(UUID clanId) {
        synchronized (lock) {
            return trustedByClan.containsKey(clanId);
        }
    }

    /** Loads the clan's list from the store when it is not loaded yet. Database thread only. */
    public void load(UUID clanId) {
        synchronized (writes) {
            loadLocked(clanId);
        }
    }

    /**
     * Grants trust when the rules allow it. Database thread only. The rules are checked against the loaded list, so
     * the limit holds under concurrent calls.
     */
    public AddResult add(UUID clanId, UUID playerId, boolean targetIsSelf, boolean targetIsMember,
            boolean targetIsEnemy, int max) {
        synchronized (writes) {
            Set<UUID> trusted = loadLocked(clanId);
            int count;
            boolean already;
            synchronized (lock) {
                count = trusted.size();
                already = trusted.contains(playerId);
            }
            AddResult result = ClaimTrustRules.decideAdd(targetIsSelf, targetIsMember, targetIsEnemy, already,
                    count, max);
            if (result == AddResult.ADDED) {
                store.add(clanId, playerId);
                synchronized (lock) {
                    trusted.add(playerId);
                }
            }
            return result;
        }
    }

    /** Revokes trust. Returns true when a row was removed. Database thread only. */
    public boolean remove(UUID clanId, UUID playerId) {
        synchronized (writes) {
            Set<UUID> trusted = loadLocked(clanId);
            int removed = store.remove(clanId, playerId);
            synchronized (lock) {
                trusted.remove(playerId);
            }
            return removed > 0;
        }
    }

    /** Drops a player from every clan's list: the player joined a clan, so trust no longer applies. */
    public void forgetPlayer(UUID playerId) {
        synchronized (writes) {
            store.deleteByPlayer(playerId);
            synchronized (lock) {
                for (Set<UUID> trusted : trustedByClan.values()) {
                    trusted.remove(playerId);
                }
            }
        }
    }

    /** Drops a disbanded clan's list from memory. The rows themselves are removed by ClanDataPurge. */
    public void forgetClan(UUID clanId) {
        synchronized (writes) {
            synchronized (lock) {
                trustedByClan.remove(clanId);
            }
        }
    }

    /** A copy of the clan's loaded list, empty when it is not loaded. */
    public Set<UUID> snapshot(UUID clanId) {
        synchronized (lock) {
            Set<UUID> trusted = trustedByClan.get(clanId);
            return trusted == null ? new HashSet<UUID>() : new HashSet<>(trusted);
        }
    }

    /** Number of players in the clan's loaded list, or -1 when it is not loaded. For tests and diagnostics. */
    public int loadedSize(UUID clanId) {
        synchronized (lock) {
            Set<UUID> trusted = trustedByClan.get(clanId);
            return trusted == null ? -1 : trusted.size();
        }
    }

    /** Caller holds {@code writes}. Returns the live set for the clan, loading it first when needed. */
    private Set<UUID> loadLocked(UUID clanId) {
        synchronized (lock) {
            Set<UUID> existing = trustedByClan.get(clanId);
            if (existing != null) {
                return existing;
            }
        }
        Set<UUID> fresh = new HashSet<>(store.load(clanId));
        synchronized (lock) {
            trustedByClan.put(clanId, fresh);
        }
        return fresh;
    }
}
