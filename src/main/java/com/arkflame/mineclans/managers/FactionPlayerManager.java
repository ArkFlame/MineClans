package com.arkflame.mineclans.managers;

import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.providers.DatabaseExecutor;

import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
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
    private final Map<UUID, FactionPlayer> factionPlayerCacheById = new ConcurrentHashMap<>();
    // Cache for faction players
    private final Map<String, FactionPlayer> factionPlayerCacheByName = new ConcurrentHashMap<>();
    private final Set<UUID> online = new HashSet<>();
    private final Set<FactionPlayer> offline = new LinkedHashSet<>();
    private final int offlineLimit;
    private final Set<String> pendingNames = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pendingIds = ConcurrentHashMap.newKeySet();
    private final BooleanSupplier serverThreadCheck;

    public FactionPlayerManager(DatabaseExecutor databaseExecutor) {
        this(databaseExecutor, MineClans::isServerTickThread);
    }

    FactionPlayerManager(DatabaseExecutor databaseExecutor, BooleanSupplier serverThreadCheck) {
        this(databaseExecutor, serverThreadCheck, 2048);
    }

    FactionPlayerManager(DatabaseExecutor databaseExecutor, BooleanSupplier serverThreadCheck, int offlineLimit) {
        this.databaseExecutor = Objects.requireNonNull(databaseExecutor, "databaseExecutor");
        this.serverThreadCheck = serverThreadCheck;
        this.offlineLimit = offlineLimit;
    }

    // Get or load a FactionPlayer by name
    public FactionPlayer getOrLoad(String name) {
        if (name == null) {
            return null;
        }
        // Check cache first
        FactionPlayer factionPlayer = factionPlayerCacheByName.get(cacheKey(name));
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
        return loaded.getPlayerId() == null ? null : cache(loaded);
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
        return loaded.getName() == null && !isOnlineNow(id) ? null : cache(loaded);
    }

    /**
     * Loads a player that is online right now. A first-time player has no database
     * row yet, so a blank profile is cached instead of returning null; otherwise
     * new players could never create or join a clan.
     */
    public FactionPlayer getOrCreate(UUID id) {
        FactionPlayer cached = factionPlayerCacheById.get(id);
        if (cached != null) {
            return cached;
        }
        FactionPlayer loaded = new FactionPlayer(id);
        loadFactionPlayerFromDatabase(id, loaded);
        return cache(loaded);
    }

    private synchronized boolean isOnlineNow(UUID id) {
        return online.contains(id);
    }

    public synchronized FactionPlayer cache(FactionPlayer factionPlayer) {
        if (factionPlayer == null) {
            return null;
        }
        UUID id = factionPlayer.getPlayerId();
        String name = factionPlayer.getName();
        FactionPlayer existing = id == null ? getIfCached(name) : getIfCached(id);
        if (existing != null) {
            return existing;
        }
        if (id != null) {
            factionPlayerCacheById.put(id, factionPlayer);
        }
        if (name != null) {
            FactionPlayer previous = factionPlayerCacheByName.put(cacheKey(name), factionPlayer);
            if (previous != null && previous.getPlayerId() == null) {
                offline.remove(previous);
            }
        }
        if (!online.contains(id)) {
            retainOffline(factionPlayer);
        }
        return factionPlayer;
    }

    public synchronized void markOnline(UUID id) {
        online.add(id);
        offline.remove(getIfCached(id));
    }

    public CompletableFuture<Void> saveOnQuit(UUID id) {
        synchronized (this) {
            online.remove(id);
        }
        return databaseExecutor.run(() -> {
            FactionPlayer player = getOrLoad(id);
            if (player == null) {
                return;
            }
            player.updateLastActive();
            try {
                saveNow(player);
            } finally {
                synchronized (this) {
                    if (!online.contains(id) && getIfCached(id) == player) {
                        retainOffline(player);
                    }
                }
            }
        });
    }

    private void retainOffline(FactionPlayer player) {
        offline.add(player);
        if (offline.size() > offlineLimit) {
            Iterator<FactionPlayer> iterator = offline.iterator();
            FactionPlayer expired = iterator.next();
            iterator.remove();
            removeIndexes(expired);
        }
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
        try {
            databaseExecutor.run(() -> getOrLoad(name)).whenComplete((ignored, error) -> pendingNames.remove(name));
        } catch (RuntimeException refused) {
            // Best-effort preload: release the guard so a later attempt can run once the pool accepts work again.
            pendingNames.remove(name);
        }
    }

    public void preloadPlayerAsync(UUID id) {
        if (id == null || databaseExecutor == null) {
            return;
        }
        if (!pendingIds.add(id)) {
            return;
        }
        try {
            databaseExecutor.run(() -> {
                FactionPlayer player = getOrLoad(id);
                if (player != null) {
                    player.getFaction();
                }
            }).whenComplete((ignored, error) -> pendingIds.remove(id));
        } catch (RuntimeException refused) {
            pendingIds.remove(id);
        }
    }

    public CompletableFuture<Void> saveAsync(FactionPlayer factionPlayer) {
        Objects.requireNonNull(factionPlayer, "factionPlayer");
        return databaseExecutor.run(() -> save(factionPlayer));
    }

    public FactionPlayer getIfCached(UUID id) {
        return id == null ? null : factionPlayerCacheById.get(id);
    }

    public FactionPlayer getIfCached(String name) {
        return name == null ? null : factionPlayerCacheByName.get(cacheKey(name));
    }

    /**
     * The player's last known name from the clan player cache, or null when the record is not cached. Never reads
     * Bukkit, so it is safe on the server or entity thread, unlike {@code Bukkit.getOfflinePlayer(id).getName()}.
     */
    public String cachedName(UUID id) {
        FactionPlayer cached = getIfCached(id);
        return cached == null ? null : cached.getName();
    }

    private static String cacheKey(String name) {
        return name == null ? null : name.toLowerCase(Locale.ROOT);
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
    public synchronized void clearFromCache(UUID playerId) {
        FactionPlayer player = getIfCached(playerId);
        if (player != null) {
            offline.remove(player);
            removeIndexes(player);
        }
    }

    private void removeIndexes(FactionPlayer player) {
        if (player.getPlayerId() != null) {
            factionPlayerCacheById.remove(player.getPlayerId(), player);
        }
        if (player.getName() != null) {
            factionPlayerCacheByName.remove(cacheKey(player.getName()), player);
        }
    }

    // Clear all faction players from cache
    public synchronized void clearFactionPlayers() {
        factionPlayerCacheById.clear();
        factionPlayerCacheByName.clear();
        offline.clear();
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
            synchronized (this) {
                String previous = factionPlayer.getName();
                if (previous != null) {
                    factionPlayerCacheByName.remove(cacheKey(previous), factionPlayer);
                }
                factionPlayer.setName(name);
                if (name != null && getIfCached(playerId) == factionPlayer) {
                    FactionPlayer replaced = factionPlayerCacheByName.put(cacheKey(name), factionPlayer);
                    if (replaced != null && replaced.getPlayerId() == null) {
                        offline.remove(replaced);
                    }
                }
            }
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
        return getIfCached(player.getUniqueId());
    }
}
