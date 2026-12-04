package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.ChatColor;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.models.RelationRequest;
import com.arkflame.mineclans.providers.daos.sql.RelationsDAO;

/**
 * Handles persisted relation requests, relation limits and the relation based
 * rules (friendly fire, chat colors). Every method that touches the database
 * must be called from the database executor.
 */
public final class RelationsService {
    private static final String[][] COLOR_DEFAULTS = {
            {"ally", "&b"}, {"truce", "&6"}, {"enemy", "&c"}, {"neutral", "&e"}, {"same-faction", "&a"}};

    private final MineClans plugin;

    public RelationsService(MineClans plugin) {
        this.plugin = plugin;
    }

    private RelationsDAO dao() {
        return plugin.getDatabaseProvider().getRelationsDAO();
    }

    private int limit(String path) {
        Object value = plugin.getConfigService().get("relations", path);
        return value instanceof Number ? clampLimit((Number) value) : 10;
    }

    /**
     * Relation limit from configuration. Clamped rather than narrowed: a large value must not wrap to a negative
     * number and silently forbid every relation. NaN falls back to the default of 10.
     */
    static int clampLimit(Number value) {
        double limit = value.doubleValue();
        if (Double.isNaN(limit)) {
            return 10;
        }
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, limit));
    }

    public int maxAllies() {
        return limit("limits.max-allies");
    }

    public int maxEnemies() {
        return limit("limits.max-enemies");
    }

    public long requestExpiryMillis() {
        Object value = plugin.getConfigService().get("relations", "requests.expiry-minutes");
        long minutes = value instanceof Number ? ((Number) value).longValue() : 60L;
        return expiryMillis(minutes);
    }

    /** Minutes to milliseconds, at least one minute and saturated so a huge setting cannot overflow negative. */
    static long expiryMillis(long minutes) {
        return Math.max(1L, Math.min(minutes, Long.MAX_VALUE / 60_000L)) * 60_000L;
    }

    public boolean requestExpired(RelationRequest request) {
        return System.currentTimeMillis() - request.getCreatedAt() > requestExpiryMillis();
    }

    /**
     * Requests a mutually agreed relation (ally or truce). Enemy and neutral are
     * one sided declarations and are applied immediately by the caller.
     */
    public RelationRequest createRequest(Faction requester, Faction target, RelationType type) {
        long now = System.currentTimeMillis();
        dao().createRequest(requester.getId(), target.getId(), type.name(), now);
        return new RelationRequest(requester.getId(), target.getId(), type.name(), now);
    }

    public Collection<RelationRequest> pendingRequests(Faction target) {
        Collection<RelationRequest> requests = new ArrayList<>();
        for (RelationRequest request : dao().getRequestsByTargetId(target.getId())) {
            if (requestExpired(request)) {
                dao().deleteRequest(request.getRequesterId(), request.getTargetId());
            } else {
                requests.add(request);
            }
        }
        return requests;
    }

    public RelationRequest findRequest(Faction target, Faction requester) {
        RelationRequest request = dao().getRequest(requester.getId(), target.getId());
        if (request != null && requestExpired(request)) {
            dao().deleteRequest(requester.getId(), target.getId());
            return null;
        }
        return request;
    }

    public void clearRequest(Faction requester, Faction target) {
        dao().deleteRequest(requester.getId(), target.getId());
    }

    public void apply(Faction faction, Faction other, RelationType type) {
        Relation previous = faction.getRelation(other.getId());
        boolean warEnded = previous != null && previous.getRelationType() == RelationType.ENEMY
                && type != RelationType.ENEMY;
        faction.setRelation(other.getId(), new Relation(faction.getId(), other.getId(), type.name()));
        dao().insertOrUpdateRelation(faction.getId(), other.getId(), type.name());
        plugin.getRedisProvider().updateRelation(faction.getId(), other.getId(), type);
        if (warEnded && plugin.getWarService() != null) {
            // Leaving the enemy relation ends the war, so its kill tally starts over next time. The war service
            // runs both deletes on the database executor, in the same pair lane as the other war writes.
            plugin.getWarService().forget(faction.getId(), other.getId());
        }
        // A declaration is not applied here: callers that declare an enemy must call
        // WarService.declared, the same hook the API uses, so the war, webhook and event all happen.
    }

    public void applyMutual(Faction faction, Faction other, RelationType type) {
        apply(faction, other, type);
        apply(other, faction, type);
    }

    public int count(Faction faction, RelationType type) {
        int total = 0;
        for (Relation relation : faction.getRelations().values()) {
            if (relation.getRelationType() == type) {
                total++;
            }
        }
        return total;
    }

    public boolean canAddAlly(Faction faction) {
        int max = maxAllies();
        return max <= 0 || count(faction, RelationType.ALLY) < max;
    }

    public boolean canAddEnemy(Faction faction) {
        int max = maxEnemies();
        return max <= 0 || count(faction, RelationType.ENEMY) < max;
    }

    public boolean friendlyFireAllowed(RelationType relation) {
        if (relation == null) {
            return true;
        }
        Object value = plugin.getConfigService().get("relations",
                "friendly-fire." + relation.name().toLowerCase(Locale.ROOT).replace('_', '-'));
        return value instanceof Boolean && (Boolean) value;
    }

    public String chatColor(RelationType relation) {
        String key = relation == null ? "neutral"
                : relation.name().toLowerCase(Locale.ROOT).replace('_', '-');
        Object value = plugin.getConfigService().get("relations", "chat-colors." + key);
        if (value instanceof String) {
            return ChatColor.translateAlternateColorCodes('&', (String) value);
        }
        for (String[] entry : COLOR_DEFAULTS) {
            if (entry[0].equals(key)) {
                return ChatColor.translateAlternateColorCodes('&', entry[1]);
            }
        }
        return ChatColor.YELLOW.toString();
    }

    public List<String> relationNames(Faction faction) {
        List<String> names = new ArrayList<>();
        for (Relation relation : faction.getRelations().values()) {
            Faction other = plugin.getFactionManager().getFactionIfCached(relation.getTargetFactionId());
            String name = other != null ? other.getName() : relation.getTargetFactionId().toString();
            names.add(name + ":" + relation.getRelationType().name().toLowerCase(Locale.ROOT));
        }
        return names;
    }

    public String colorizeName(Faction viewer, UUID targetFactionId) {
        RelationType relation = viewer == null || targetFactionId == null ? RelationType.NEUTRAL
                : viewer.getRelationType(targetFactionId);
        return chatColor(relation);
    }
}
