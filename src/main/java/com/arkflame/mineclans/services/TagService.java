package com.arkflame.mineclans.services;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.ClanTagRules.Problem;
import com.arkflame.mineclans.utils.OrderedLanes;

/**
 * Owns the short clan tags (tag.yml). A tag is stored as a key/value feature row of the clan
 * ({@code feature = "tag"}), so no schema change is needed. The in-memory map is the cache read
 * by chat and placeholders; the uniqueness index is reserved synchronously before the database
 * write, so two leaders cannot claim the same tag while the save is in flight.
 */
public final class TagService {
    public static final String FEATURE = "tag";
    private static final String KEY = "value";

    /** Result of a tag change, reported back to the player. */
    public enum Outcome { SAVED, CLEARED, DISABLED, EMPTY, TOO_SHORT, TOO_LONG, BAD_CHARACTERS, BLACKLISTED, TAKEN, ERROR }

    private final MineClans plugin;
    /** Faction id to stored tag (raw, colour codes kept as typed when allowed). */
    private final Map<UUID, String> tags = new ConcurrentHashMap<>();
    /** Lower-cased visible tag to the faction holding it. */
    private final Map<String, UUID> owners = new ConcurrentHashMap<>();
    /** Per-clan lane for the database writes, so a quick set and clear land in call order. */
    private final OrderedLanes<UUID> writes = new OrderedLanes<>();

    public TagService(MineClans plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled(FEATURE);
    }

    public int minLength() {
        return Math.max(1, plugin.getConfigService().getInt(FEATURE, "min-length", ClanTagRules.DEFAULT_MIN_LENGTH));
    }

    public int maxLength() {
        return Math.max(minLength(), plugin.getConfigService().getInt(FEATURE, "max-length", ClanTagRules.DEFAULT_MAX_LENGTH));
    }

    /** Loads every stored tag once at start-up, off the server thread. */
    public void load() {
        plugin.getDatabaseExecutor().run(() -> plugin.getDatabaseProvider().getFactionDAO()
                .loadFeatureValues(FEATURE, (id, entry) -> {
                    if (KEY.equals(entry.getKey()) && entry.getValue() != null) {
                        remember(id, entry.getValue());
                    }
                })).exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "MineClans could not load clan tags", error);
                    return null;
                });
    }

    /** Copies the cached tag onto a faction that has just entered the faction cache. */
    public void applyTo(Faction faction) {
        if (faction != null && faction.getId() != null) {
            faction.setTag(tags.get(faction.getId()));
        }
    }

    /** The stored tag of a clan, or null when it has none. */
    public String tagOf(UUID factionId) {
        return factionId == null ? null : tags.get(factionId);
    }

    /**
     * The text chat and placeholders show: the tag when tags are enabled and one is set,
     * otherwise the clan name.
     */
    public String display(Faction faction) {
        String tag = enabled() && faction.getId() != null ? tags.get(faction.getId()) : null;
        return tag != null ? tag : faction.getDisplayName();
    }

    /**
     * Validates and saves a tag. Validation and the uniqueness reservation run on the calling
     * (server) thread; the database write runs on the database executor and rolls the
     * reservation back if it fails.
     */
    public CompletableFuture<Outcome> set(Faction faction, String raw, boolean allowColor) {
        if (!enabled()) {
            return CompletableFuture.completedFuture(Outcome.DISABLED);
        }
        Problem problem = ClanTagRules.problem(raw, allowColor, minLength(), maxLength());
        if (problem != Problem.NONE) {
            return CompletableFuture.completedFuture(outcome(problem));
        }
        final UUID id = faction.getId();
        final String stored = ClanTagRules.store(raw, allowColor);
        final String key = ClanTagRules.uniqueKey(stored);
        UUID holder = owners.putIfAbsent(key, id);
        if (holder != null && !holder.equals(id)) {
            return CompletableFuture.completedFuture(Outcome.TAKEN);
        }
        final String previous = tags.get(id);
        final String previousKey = previous == null ? null : ClanTagRules.uniqueKey(previous);
        // Any non-exception result counts as saved: an identical re-save changes zero rows on MySQL.
        return writes.submit(id, () -> plugin.getDatabaseExecutor().supply(() -> {
            boolean live = plugin.getDisbandTombstones().writeIfLive(id, () ->
                    plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, KEY, stored));
            if (!live) {
                // The clan is disbanding: the tag is not stored and must not count as saved.
                throw new IllegalStateException("clan no longer exists; tag not saved");
            }
            return Boolean.TRUE;
        })).handle((saved, error) -> {
            if (error != null) {
                if (!key.equals(previousKey)) {
                    owners.remove(key, id);
                }
                plugin.getLogger().log(Level.WARNING, "MineClans could not save a clan tag", error);
                return Outcome.ERROR;
            }
            if (previousKey != null && !previousKey.equals(key)) {
                owners.remove(previousKey, id);
            }
            tags.put(id, stored);
            faction.setTag(stored);
            return Outcome.SAVED;
        });
    }

    /** Removes the clan tag; the clan name is shown again. */
    public CompletableFuture<Outcome> clear(Faction faction) {
        if (!enabled()) {
            return CompletableFuture.completedFuture(Outcome.DISABLED);
        }
        final UUID id = faction.getId();
        final String previous = tags.remove(id);
        if (previous != null) {
            owners.remove(ClanTagRules.uniqueKey(previous), id);
        }
        faction.setTag(null);
        return writes.submit(id, () -> plugin.getDatabaseExecutor().supply(() -> {
            // A disbanded clan's tag row goes with the clan delete, so a skipped clear has nothing left to undo.
            plugin.getDisbandTombstones().writeIfLive(id, () ->
                    plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, KEY, null));
            return Outcome.CLEARED;
        })).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not clear a clan tag", error);
            // The row still holds the tag, so the cache and the uniqueness index must keep it too.
            if (previous != null) {
                tags.put(id, previous);
                owners.put(ClanTagRules.uniqueKey(previous), id);
                faction.setTag(previous);
            }
            return Outcome.ERROR;
        });
    }

    /** Forgets a disbanded clan's tag so the name becomes free again. */
    public void forget(UUID factionId) {
        String previous = tags.remove(factionId);
        if (previous != null) {
            owners.remove(ClanTagRules.uniqueKey(previous), factionId);
        }
    }

    private void remember(UUID id, String stored) {
        tags.put(id, stored);
        owners.put(ClanTagRules.uniqueKey(stored), id);
        Faction cached = plugin.getFactionManager() == null ? null : plugin.getFactionManager().getFactionIfCached(id);
        if (cached != null) {
            cached.setTag(stored);
        }
    }

    static Outcome outcome(Problem problem) {
        switch (problem) {
            case EMPTY: return Outcome.EMPTY;
            case TOO_SHORT: return Outcome.TOO_SHORT;
            case TOO_LONG: return Outcome.TOO_LONG;
            case BAD_CHARACTERS: return Outcome.BAD_CHARACTERS;
            case BLACKLISTED: return Outcome.BLACKLISTED;
            default: return Outcome.ERROR;
        }
    }
}
