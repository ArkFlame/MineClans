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

/**
 * Resolves the per-role command toggles of a clan. Defaults live in roles.yml;
 * leaders can override a single role/permission pair, persisted per faction.
 */
public final class RolesService {
    private static final String FEATURE = "roles";

    private final MineClans plugin;
    private final Map<UUID, Map<String, Boolean>> overrides = new ConcurrentHashMap<>();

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
            Map<String, Boolean> values = overrides.computeIfAbsent(factionId,
                    ignored -> new ConcurrentHashMap<>());
            values.clear();
            for (Map.Entry<String, String> entry : plugin.getDatabaseProvider().getFactionDAO()
                    .getFeatures(factionId, FEATURE).entrySet()) {
                values.put(entry.getKey().toLowerCase(Locale.ROOT), Boolean.valueOf(entry.getValue()));
            }
        });
    }

    public boolean allows(Faction faction, Rank role, String permission) {
        if (role == null || permission == null) {
            return false;
        }
        if (role == Rank.LEADER) {
            return true;
        }
        if (faction != null) {
            Boolean override = overrides.getOrDefault(faction.getId(), Collections.emptyMap())
                    .get(key(role, permission).toLowerCase(Locale.ROOT));
            if (override != null) {
                return override;
            }
        }
        Object value = plugin.getConfigService().get(FEATURE, "roles." + key(role, permission));
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        Boolean fallback = defaults().get(key(role, permission));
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

    @SuppressWarnings("unchecked")
    public java.util.List<String> permissions() {
        Object value = plugin.getConfigService().get(FEATURE, "permissions");
        if (value instanceof java.util.List) {
            return (java.util.List<String>) value;
        }
        return java.util.Arrays.asList("invite", "kick", "claim", "unclaim", "withdraw", "warp", "chest");
    }

    public Map<String, Boolean> values(Faction faction, Rank role) {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String permission : permissions()) {
            values.put(permission, allows(faction, role, permission));
        }
        return values;
    }

    public boolean set(Faction faction, Rank role, String permission, boolean allow) {
        if (faction == null || role == null || permission == null
                || !permissions().contains(permission.toLowerCase(Locale.ROOT))) {
            return false;
        }
        String key = key(role, permission);
        plugin.getDatabaseProvider().getFactionDAO().setFeature(faction.getId(), FEATURE, key,
                Boolean.toString(allow));
        overrides.computeIfAbsent(faction.getId(), ignored -> new ConcurrentHashMap<>())
                .put(key.toLowerCase(Locale.ROOT), allow);
        return true;
    }

    public void clear(Faction faction) {
        if (faction == null) {
            return;
        }
        plugin.getDatabaseProvider().getFactionDAO().clearFeature(faction.getId(), FEATURE);
        overrides.remove(faction.getId());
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
