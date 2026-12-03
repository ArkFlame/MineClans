package com.arkflame.mineclans.managers;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.daos.sql.ScoreDAO;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class LeaderboardManager {
    private final DatabaseExecutor databaseExecutor;
    private final ScoreDAO scoreDAO;
    private final Map<Integer, AtomicReference<UUID>> cacheManagerByPosition;
    private final Map<UUID, Integer> cacheManagerByFaction;

    public LeaderboardManager(DatabaseExecutor databaseExecutor, ScoreDAO scoreDAO) {
        this.databaseExecutor = databaseExecutor;
        this.scoreDAO = scoreDAO;
        this.cacheManagerByPosition = new ConcurrentHashMap<>();
        this.cacheManagerByFaction = new ConcurrentHashMap<>();
    }

    public Faction getFactionByPosition(int position) {
        if (cacheManagerByPosition.containsKey(position)) {
            UUID id = cacheManagerByPosition.get(position).get();
            if (id != null) {
                return MineClans.getInstance().getAPI().getFaction(id);
            } else {
                return null;
            }
        }
        UUID id = scoreDAO.getFactionIdByPosition(position);
        updateCache(position, id);
        if (id == null) {
            return null; // Handle case where no faction exists at this position
        }
        return MineClans.getInstance().getAPI().getFaction(id);
    }

    public int getPositionByFaction(UUID factionId) {
        Integer position = cacheManagerByFaction.get(factionId);
        if (position != null) {
            return position;
        }
        position = scoreDAO.getFactionPosition(factionId);
        updateCache(position, factionId);
        return position;
    }

    public void onFactionUpdateScore(UUID factionId) {
        int newPosition = scoreDAO.getFactionPosition(factionId);
        Integer cachedPosition = cacheManagerByFaction.get(factionId);

        if (cachedPosition != null && newPosition != cachedPosition) {
            clearCache();
        }
        updateCache(newPosition, factionId);
    }

    private void updateCache(int position, UUID factionId) {
        // Reuse the existing reference so a score update does not allocate.
        cacheManagerByPosition.computeIfAbsent(position, ignored -> new AtomicReference<>()).set(factionId);
        if (factionId != null) {
            cacheManagerByFaction.put(factionId, position);
        }
    }

    public Faction getFactionByPositionCached(int position) {
        AtomicReference<UUID> reference = cacheManagerByPosition.get(position);
        UUID id = reference == null ? null : reference.get();
        return id == null ? null : MineClans.getInstance().getFactionManager().getFactionIfCached(id);
    }

    public void preloadPosition(int position) {
        if (databaseExecutor != null) {
            databaseExecutor.run(() -> getFactionByPosition(position));
        }
    }

    public void removeFaction(UUID factionId) {
        databaseExecutor.runOrInline(() -> {
            scoreDAO.removeFaction(factionId);
            invalidateAfterFactionRemoval();
        });
    }

    public void invalidateAfterFactionRemoval() {
        clearCache();
    }

    private void clearCache() {
        cacheManagerByPosition.clear();
        cacheManagerByFaction.clear();
    }
}
