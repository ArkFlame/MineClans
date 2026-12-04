package com.arkflame.mineclans.services;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.OrderedLanes;

/**
 * Resolves the per-role command toggles of a clan. Defaults live in roles.yml;
 * leaders can override a single role/permission pair, persisted per faction.
 */
public final class RolesService {
    private static final String FEATURE = "roles";
    private static final java.util.List<String> DEFAULT_PERMISSIONS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("invite", "kick", "claim", "unclaim", "withdraw", "warp", "chest"));

    private final MineClans plugin;
    private final RolePermissionCatalogue catalogue = new RolePermissionCatalogue();
    private final Map<UUID, Map<String, Boolean>> overrides = new ConcurrentHashMap<>();
    /** Per-clan lane for the database writes of set and clear, so they reach the database in call order. */
    private final OrderedLanes<UUID> writes = new OrderedLanes<>();

    public RolesService(MineClans plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfigService().isEnabled("roles");
    }

    public static String key(Rank role, String permission) {
        return role.name().toLowerCase(Locale.ROOT) + "." + permission;
    }

    public void load() {
        plugin.getDatabaseExecutor().run(() -> plugin.getDatabaseProvider().getFactionDAO()
                .loadFeatureValues(FEATURE, (id, entry) -> overrides
                        .computeIfAbsent(id, ignored -> new ConcurrentHashMap<>())
                        .put(entry.getKey().toLowerCase(Locale.ROOT), Boolean.valueOf(entry.getValue()))))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "MineClans could not load role permissions", error);
                    return null;
                });
    }

    public void refresh(UUID factionId) {
        plugin.getDatabaseExecutor().run(() -> {
            DisbandTombstones tombstones = plugin.getDisbandTombstones();
            if (tombstones.isDisbanded(factionId)) {
                // Never re-create the map of a clan that is being disbanded.
                overrides.remove(factionId);
                return;
            }
            // Build the complete map first, then swap it in: readers never see a cleared or half-loaded map,
            // and a failed database read leaves the previous overrides in place.
            Map<String, Boolean> fresh = new ConcurrentHashMap<>();
            for (Map.Entry<String, String> entry : plugin.getDatabaseProvider().getFactionDAO()
                    .getFeatures(factionId, FEATURE).entrySet()) {
                fresh.put(entry.getKey().toLowerCase(Locale.ROOT), Boolean.valueOf(entry.getValue()));
            }
            tombstones.writeIfLive(factionId, () -> overrides.put(factionId, fresh));
        });
    }

    public boolean allows(Faction faction, Rank role, String permission) {
        String name = RolePermissionRules.normalise(permission);
        if (role == null || name == null) {
            return false;
        }
        if (role == Rank.LEADER) {
            return true;
        }
        if (faction != null) {
            Boolean override = overrides.getOrDefault(faction.getId(), Collections.emptyMap())
                    .get(key(role, name));
            if (override != null) {
                return override;
            }
        }
        Object value = plugin.getConfigService().get(FEATURE, "roles." + key(role, name));
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        Boolean fallback = defaults().get(key(role, name));
        return fallback != null && fallback;
    }

    private Map<String, Boolean> defaults() {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        for (String permission : permissions()) {
            for (Rank rank : Rank.values()) {
                defaults.put(key(rank, permission), !rank.isLowerThan(Rank.MODERATOR)
                        && (rank != Rank.RECRUIT || "chest".equals(permission) || "warp".equals(permission)));
            }
        }
        return defaults;
    }

    /** The canonical permission names: lower-case, trimmed, no blanks or duplicates. Normalised once per config load. */
    public java.util.List<String> permissions() {
        Object value = plugin.getConfigService().get(FEATURE, "permissions");
        return catalogue.resolve(value, DEFAULT_PERMISSIONS, message -> plugin.getLogger().warning(message));
    }

    public Map<String, Boolean> values(Faction faction, Rank role) {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String permission : permissions()) {
            values.put(permission, allows(faction, role, permission));
        }
        return values;
    }

    public boolean set(Faction faction, Rank role, String permission, boolean allow) {
        String name = RolePermissionRules.normalise(permission);
        if (faction == null || role == null || name == null || !permissions().contains(name)) {
            return false;
        }
        UUID factionId = faction.getId();
        if (plugin.getDisbandTombstones().isDisbanded(factionId)) {
            return false;
        }
        String key = key(role, name);
        // The cache updates at once; the write runs on the database executor so the command thread never blocks.
        overrides.computeIfAbsent(factionId, ignored -> new ConcurrentHashMap<>())
                .put(key.toLowerCase(Locale.ROOT), allow);
        String stored = Boolean.toString(allow);
        // Writes for one clan run in submission order, so a quick set-then-clear cannot land reversed.
        writes.submit(factionId, () -> plugin.getDatabaseExecutor().run(() -> plugin.getDisbandTombstones()
                .writeIfLive(factionId, () -> plugin.getDatabaseProvider().getFactionDAO()
                        .setFeature(factionId, FEATURE, key, stored))))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "MineClans could not save a role permission", error);
                    return null;
                });
        return true;
    }

    /** Drops the cached role overrides of a disbanded faction. The stored rows go with the faction. */
    public void forgetFaction(UUID factionId) {
        if (factionId != null) {
            overrides.remove(factionId);
        }
    }

    public void clear(Faction faction) {
        if (faction == null) {
            return;
        }
        UUID factionId = faction.getId();
        overrides.remove(factionId);
        writes.submit(factionId, () -> plugin.getDatabaseExecutor().run(() -> plugin.getDisbandTombstones()
                .writeIfLive(factionId, () -> plugin.getDatabaseProvider().getFactionDAO()
                        .clearFeature(factionId, FEATURE))))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "MineClans could not clear role permissions", error);
                    return null;
                });
    }

    public boolean can(FactionPlayer member, String permission) {
        return member != null && allows(member.getFaction(), member.getRank(), permission);
    }

    public static Rank parseRole(String text) {
        if (text == null) {
            return null;
        }
        for (Rank rank : Rank.values()) {
            if (rank.name().equalsIgnoreCase(text)) {
                return rank;
            }
        }
        return null;
    }
}
