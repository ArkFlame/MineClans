package com.arkflame.mineclans.managers;

import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.providers.DatabaseExecutor;

import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import org.bukkit.entity.Player;

public class FactionPlayerManager {
    private final DatabaseExecutor databaseExecutor;

    // Cache for faction players
    private Map<UUID, FactionPlayer> factionPlayerCacheById = new ConcurrentHashMap<>();
    // Cache for faction players
    private Map<String, FactionPlayer> factionPlayerCacheByName = new ConcurrentHashMap<>();
    private final Set<String> pendingNames = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pendingIds = ConcurrentHashMap.newKeySet();
    private final BooleanSupplier serverThreadCheck;

    public FactionPlayerManager(DatabaseExecutor databaseExecutor) {
        this(databaseExecutor, MineClans::isServerTickThread);
    }

    FactionPlayerManager(DatabaseExecutor databaseExecutor, BooleanSupplier serverThreadCheck) {
        this.databaseExecutor = Objects.requireNonNull(databaseExecutor, "databaseExecutor");
        this.serverThreadCheck = serverThreadCheck;
    }

    // Get or load a FactionPlayer by name
    public FactionPlayer getOrLoad(String name) {
        if (name == null) {
            return null;
        }
        // Check cache first
        FactionPlayer factionPlayer = factionPlayerCacheByName.get(name);
        if (factionPlayer != null) {
            return factionPlayer;
        }

        // If not in cache, load from database
        if (serverThreadCheck.getAsBoolean()) {
            preloadPlayerAsync(name);
            return null;
        }
        FactionPlayer loaded = new FactionPlayer(name);
        loadFactionPlayerFromDatabase(name, loaded);
        return cache(loaded);
    }

    // Get or load a FactionPlayer by UUID
    public FactionPlayer getOrLoad(UUID id) {
        if (id == null) {
            return null;
        }
        // Check cache first
        FactionPlayer factionPlayer = factionPlayerCacheById.get(id);
        if (factionPlayer != null) {
            return factionPlayer;
        }

        // If not in cache, load from database
        if (serverThreadCheck.getAsBoolean()) {
            preloadPlayerAsync(id);
            return null;
        }
        FactionPlayer loaded = new FactionPlayer(id);
        loadFactionPlayerFromDatabase(id, loaded);
        return cache(loaded);
    }

    public FactionPlayer cache(FactionPlayer factionPlayer) {
        if (factionPlayer != null) {
            if (factionPlayer.getPlayerId() != null) {
                pendingIds.remove(factionPlayer.getPlayerId());
                factionPlayerCacheById.put(factionPlayer.getPlayerId(), factionPlayer);
            }
            if (factionPlayer.getName() != null) {
                pendingNames.remove(factionPlayer.getName());
                factionPlayerCacheByName.put(factionPlayer.getName(), factionPlayer);
            }
        }
        return factionPlayer;
    }

    public FactionPlayer getOrLoad(Player player) {
        if (player == null) {
            return null;
        }
        return getOrLoad(player.getUniqueId());
    }

    public CompletableFuture<FactionPlayer> preloadAsync(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return databaseExecutor.supply(() -> {
            FactionPlayer factionPlayer = getOrLoad(playerId);
            if (factionPlayer == null) {
                throw new IllegalStateException("FactionPlayer preload returned null for UUID " + playerId);
            }
            factionPlayer.getFaction();
            return factionPlayer;
        });
    }

    public void preloadPlayerAsync(String name) {
        if (name == null || databaseExecutor == null) {
            return;
        }
        if (!pendingNames.add(name)) {
            return;
        }
        databaseExecutor.run(() -> {
            try {
                getOrLoad(name);
            } finally {
                pendingNames.remove(name);
            }
        });
    }

    public void preloadPlayerAsync(UUID id) {
        if (id == null || databaseExecutor == null) {
            return;
        }
        if (!pendingIds.add(id)) {
            return;
        }
        databaseExecutor.run(() -> {
            try {
                getOrLoad(id);
            } finally {
                pendingIds.remove(id);
            }
        });
    }

    public CompletableFuture<Void> saveAsync(FactionPlayer factionPlayer) {
        Objects.requireNonNull(factionPlayer, "factionPlayer");
        return databaseExecutor.run(() -> save(factionPlayer));
    }

    public FactionPlayer getIfCached(UUID id) {
        return id == null ? null : factionPlayerCacheById.get(id);
    }

    public FactionPlayer getIfCached(String name) {
        return name == null ? null : factionPlayerCacheByName.get(name);
    }

    public void save(UUID uuid) {
        if (uuid == null) {
            return;
        }
        databaseExecutor.runOrInline(() -> saveNow(getOrLoad(uuid)));
    }

    // Save a FactionPlayer to the database
    public void save(FactionPlayer factionPlayer) {
        if (factionPlayer == null)
            return;
        databaseExecutor.runOrInline(() -> saveNow(factionPlayer));
    }

    private void saveNow(FactionPlayer factionPlayer) {
        if (factionPlayer == null)
            return;
        MineClans.getInstance().getDatabaseProvider().getFactionPlayerDAO().insertOrUpdatePlayer(factionPlayer);
    }

    // Clear a FactionPlayer from the cache
    public void clearFromCache(UUID playerId) {
        factionPlayerCacheById.remove(playerId);
    }

    // Clear all faction players from cache
    public void clearFactionPlayers() {
        factionPlayerCacheById.clear();
    }

    // Placeholder method to load faction player from database
    public FactionPlayer loadFactionPlayerFromDatabase(UUID playerId, FactionPlayer factionPlayer) {
        return MineClans.getInstance().getDatabaseProvider().getFactionPlayerDAO().getPlayerById(playerId, factionPlayer);
    }

    public FactionPlayer loadFactionPlayerFromDatabase(String name, FactionPlayer factionPlayer) {
        return MineClans.getInstance().getDatabaseProvider().getFactionPlayerDAO().getPlayerByName(name, factionPlayer);
    }

    public void updateJoinDate(UUID playerId) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null && factionPlayer.getJoinDate() == null) {
            factionPlayer.setJoinDate(new Date());
        }
    }

    // Update a FactionPlayer's last active time
    public void updateLastActive(UUID playerId) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null) {
            factionPlayer.setLastActive(new Date());
        }
    }

    // Add a death to a FactionPlayer
    public void addDeath(UUID playerId) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null) {
            factionPlayer.setDeaths(factionPlayer.getDeaths() + 1);
        }
    }

    // Update a FactionPlayer's faction
    public void updateFaction(UUID playerId, Faction faction) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null) {
            factionPlayer.setFaction(faction);
        }
    }

    public void updateName(UUID playerId, String name) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null) {
            factionPlayer.setName(name);
        }
    }

    // Update a FactionPlayer's rank
    public void updateRank(UUID playerId, Rank rank) {
        FactionPlayer factionPlayer = getOrLoad(playerId);
        if (factionPlayer != null) {
            Faction faction = factionPlayer.getFaction();
            if (faction != null) {
                faction.setRank(playerId, rank);
            }
        }
    }

    public FactionPlayer get(Player player) {
        if (this.factionPlayerCacheById.containsKey(player.getUniqueId())) {
            return this.factionPlayerCacheById.get(player.getUniqueId());
        } else {
            return null;
        }
    }
}
