package com.arkflame.mineclans.managers;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.LocationData;

public class FactionManager {
    // Cache for factions by Name
    private Map<String, Faction> factionCacheByName = new ConcurrentHashMap<>();
    // Cache for factions by ID
    private Map<UUID, Faction> factionCacheByID = new ConcurrentHashMap<>();
    private final Set<String> pendingNames = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pendingIds = ConcurrentHashMap.newKeySet();
    private final DatabaseExecutor databaseExecutor;
    private final BooleanSupplier serverThreadCheck;

    public FactionManager(DatabaseExecutor databaseExecutor) {
        this(databaseExecutor, MineClans::isServerTickThread);
    }

    FactionManager(DatabaseExecutor databaseExecutor, BooleanSupplier serverThreadCheck) {
        this.databaseExecutor = databaseExecutor;
        this.serverThreadCheck = serverThreadCheck;
    }

    public synchronized Faction cache(Faction faction) {
        if (faction != null) {
            if (faction.getName() != null) {
                String key = faction.getName();
                pendingNames.remove(key);
                factionCacheByName.put(key, faction);
            }
            if (faction.getId() != null) {
                pendingIds.remove(faction.getId());
                factionCacheByID.put(faction.getId(), faction);
            }
        }
        return faction;
    }

    // Get faction from cache or load from database
    public Faction getFaction(String name) {
        if (name == null) {
            return null;
        }
        name = name.toLowerCase(Locale.ROOT);
        // Check cache first
        Faction faction = factionCacheByName.get(name);
        if (faction != null) {
            return faction;
        }

        // If not in cache, load from database
        if (serverThreadCheck.getAsBoolean()) {
            preloadFactionAsync(name);
            return null;
        }
        Faction loaded = new Faction(name);
        if (loadFactionFromDatabase(name, loaded)) {
            return cache(loaded);
        }
        return null;
    }

    // Get faction from cache or load from database
    public Faction getFaction(UUID id) {
        if (id == null) {
            return null;
        }
        // Check cache first
        Faction faction = factionCacheByID.get(id);
        if (faction != null) {
            return faction;
        }

        // If not in cache, load from database
        if (serverThreadCheck.getAsBoolean()) {
            preloadFactionAsync(id);
            return null;
        }
        Faction loaded = new Faction(id);
        if (loadFactionFromDatabase(id, loaded)) {
            return cache(loaded);
        }
        return null;
    }

    public Faction getFactionIfCached(String name) {
        if (name == null) {
            return null;
        }
        return factionCacheByName.get(name.toLowerCase(Locale.ROOT));
    }

    public Faction getFactionIfCached(UUID id) {
        return id == null ? null : factionCacheByID.get(id);
    }

    public Set<String> getCachedNames() {
        return Collections.unmodifiableSet(factionCacheByName.keySet());
    }

    public void preloadFactionAsync(String name) {
        if (name == null || databaseExecutor == null) {
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        if (!pendingNames.add(key)) {
            return;
        }
        databaseExecutor.run(() -> {
            try {
                getFaction(key);
            } finally {
                pendingNames.remove(key);
            }
        });
    }

    public void preloadFactionAsync(UUID id) {
        if (id == null || databaseExecutor == null) {
            return;
        }
        if (!pendingIds.add(id)) {
            return;
        }
        databaseExecutor.run(() -> {
            try {
                getFaction(id);
            } finally {
                pendingIds.remove(id);
            }
        });
    }

    public boolean loadFactionFromDatabase(String name, Faction faction) {
        return MineClans.getInstance().getDatabaseProvider().getFactionDAO().getFactionByName(name, faction);
    }

    public boolean loadFactionFromDatabase(UUID id, Faction faction) {
        return MineClans.getInstance().getDatabaseProvider().getFactionDAO().getFactionById(id, faction);
    }

    // Save a faction to the database
    public void saveFactionToDatabase(Faction faction) {
        databaseExecutor.runOrInline(() -> {
            MineClans.getInstance().getDatabaseProvider().getFactionDAO().insertOrUpdateFaction(faction);
            MineClans.getInstance().getScoreManager().updateScore(faction.getId(), faction.getScore());
        });
    }

    // Remove a faction from the database
    public void removeFactionFromDatabase(Faction faction) {
        databaseExecutor.runOrInline(() -> {
            MineClans.getInstance().getDatabaseProvider().getScoreDAO().removeFaction(faction.getId());
            MineClans.getInstance().getDatabaseProvider().getFactionDAO().disbandFaction(faction);
            faction.disbandFaction();
        });
    }

    public void removeFactionFromCache(Faction faction) {
        Objects.requireNonNull(faction, "faction");
        UUID factionId = Objects.requireNonNull(faction.getId(), "faction.id");
        String factionName = Objects.requireNonNull(faction.getName(), "faction.name");
        faction.disbandFaction();
        factionCacheByName.remove(factionName, faction);
        factionCacheByID.remove(factionId, faction);
    }

    // Create a new faction
    public Faction createFaction(UUID playerId, String factionName) {
        return createFaction(playerId, factionName, UUID.randomUUID());
    }

    // Create a new faction
    public synchronized Faction createFaction(UUID playerId, String factionName, UUID factionId) {
        FactionNamingUtil.checkName(factionName);
        if (getFactionIfCached(factionName) != null || getFactionIfCached(factionId) != null) {
            return null;
        }
        Faction newFaction = new Faction(factionId, playerId, factionName, factionName);
        cache(newFaction);
        return newFaction;
    }

    // Clear all factions from cache
    public void clearFactions() {
        factionCacheByName.clear();
        factionCacheByID.clear();
    }

    // Add a player to a faction
    public void addPlayer(UUID factionId, UUID playerId) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.addMember(playerId);
        }
    }

    // Remove a player from a faction
    public void removePlayer(UUID factionId, UUID playerId) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.removeMember(playerId);
        }
    }

    // Disband a faction
    public void disbandFaction(UUID factionId) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.disbandFaction();
            factionCacheByName.remove(faction.getName());
            factionCacheByID.remove(faction.getId());
        }
    }

    // Get a faction's balance
    public double getFactionBalance(String factionName) {
        Faction faction = getFaction(factionName);
        return faction != null ? faction.getBalance() : 0;
    }

    // Set a faction's balance
    public void setFactionBalance(UUID factionId, double balance) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setBalance(balance);
        }
    }

    // Update a faction's relation with another faction
    public void updateFactionRelation(UUID factionId, UUID targetFactionId, String relation) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setRelation(targetFactionId, new Relation(faction.getId(), targetFactionId, relation));
        }
    }

    // Set chest permissions for a role in a faction
    public void setFactionChestPermission(UUID factionId, String role, boolean permission) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setChestPermission(role, permission);
        }
    }

    // Add an invitation to join a faction
    public void invitePlayerToFaction(UUID factionId, UUID playerId) {
        invitePlayerToFaction(factionId, playerId, 0);
    }

    public void invitePlayerToFaction(UUID factionId, UUID playerId, long deadline) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.invitePlayer(playerId, deadline);
        }
    }

    // Remove an invitation to join a faction
    public void uninvitePlayerFromFaction(UUID factionId, UUID playerId) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.uninvitePlayer(playerId);
        }
    }

    public void updateFactionOwner(UUID factionId, UUID ownerId) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setOwner(ownerId);
        }
    }

    public synchronized boolean updateFactionName(UUID factionId, String newName) {
        FactionNamingUtil.checkName(newName);
        Faction faction = getFaction(factionId);
        if (faction == null || getFactionIfCached(newName) != null) {
            return false;
        }
        String oldName = faction.getName();
        faction.setName(newName);
        faction.setRenameCooldown();
        factionCacheByName.remove(oldName, faction);
        cache(faction);
        return true;
    }

    public void updateFactionDisplayName(UUID factionId, String displayName) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setDisplayName(displayName);
        }
    }

    public void updateFriendlyFire(UUID factionId, boolean friendlyFire) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setFriendlyFire(friendlyFire);
        }
    }

    public void updateHome(UUID factionId, LocationData location) {
        Faction faction = getFaction(factionId);
        if (faction != null) {
            faction.setHome(location);
        }
    }

    public RelationType getEffectiveRelation(Faction faction1, Faction faction2) {
        if (faction1 == null || faction2 == null) {
            return RelationType.NEUTRAL; // Default relation if either faction is not found
        }

        if (faction1 == faction2 || faction1.getId().equals(faction2.getId())) {
            return RelationType.SAME_FACTION; // Same faction
        }

        RelationType relationFrom1To2 = faction1.getRelationType(faction2.getId());
        RelationType relationFrom2To1 = faction2.getRelationType(faction1.getId());

        if (relationFrom1To2 == RelationType.ENEMY || relationFrom2To1 == RelationType.ENEMY) {
            return RelationType.ENEMY;
        }
        if (relationFrom1To2 == RelationType.ALLY && relationFrom2To1 == RelationType.ALLY) {
            return RelationType.ALLY;
        }
        if (relationFrom1To2 == RelationType.TRUCE && relationFrom2To1 == RelationType.TRUCE) {
            return RelationType.TRUCE;
        }
        if (relationFrom1To2 == RelationType.TRUCE || relationFrom2To1 == RelationType.TRUCE) {
            return RelationType.TRUCE;
        }
        if (relationFrom1To2 == RelationType.NEUTRAL && relationFrom2To1 == RelationType.NEUTRAL) {
            return RelationType.NEUTRAL;
        }

        return RelationType.NEUTRAL; // Default relation if no specific relation is found
    }

    public RelationType getEffectiveRelation(UUID factionId1, UUID factionId2) {
        Faction faction1 = getFaction(factionId1);
        Faction faction2 = getFaction(factionId2);
        return getEffectiveRelation(faction1, faction2);
    }

    public RelationType getEffectiveRelation(String factionName1, String factionName2) {
        Faction faction1 = getFaction(factionName1);
        Faction faction2 = getFaction(factionName2);
        return getEffectiveRelation(faction1, faction2);
    }

    public boolean deposit(UUID factionId, double amount) {
        return changeBalance(factionId, amount, true);
    }

    public boolean withdraw(UUID factionId, double amount) {
        return changeBalance(factionId, amount, false);
    }

    private boolean changeBalance(UUID factionId, double amount, boolean deposit) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return false;
        }
        Faction faction = getFaction(factionId);
        if (faction == null) {
            return false;
        }
        synchronized (faction) {
            double currentBalance = faction.getBalance();
            double newBalance = currentBalance + (deposit ? amount : -amount);
            if (!Double.isFinite(newBalance) || newBalance < 0 || newBalance == currentBalance) {
                return false;
            }
            faction.setBalance(newBalance);
            return true;
        }
    }

    public void sendFactionMessage(Faction faction, String message) {
        faction.sendMessage(message);
    }

    public void sendAllianceMessage(Faction faction, String message) {
        forEachAlliedFaction(faction, ally -> ally.sendMessage(message));
    }

    public void sendLocalizedChat(Faction faction, String senderName, String message, boolean alliance) {
        Consumer<Player> send = player -> {
            String key = alliance ? "factions.chat.prefix_alliance" : "factions.chat.prefix";
            String prefix = MineClans.getInstance().getMessages(player).getText(key,
                    "%player%", senderName, "%faction%", faction.getDisplayName());
            ChatColors.sendMessage(player, prefix + message);
        };
        faction.forEachOnlinePlayer(send);
        if (alliance) forEachAlliedFaction(faction, ally -> ally.forEachOnlinePlayer(send));
    }

    private void forEachAlliedFaction(Faction faction, Consumer<Faction> action) {
        Map<UUID, Relation> relations = faction.getRelations();
        for (Map.Entry<UUID, Relation> entry : relations.entrySet()) {
            UUID relatedFactionId = entry.getKey();
            Relation relation = entry.getValue();

            // Check if the relation is an alliance
            if (relation.getRelationType() == RelationType.ALLY) {
                Faction relatedFaction = getFactionIfCached(relatedFactionId);
                if (relatedFaction == null) {
                    preloadFactionAsync(relatedFactionId);
                    continue;
                }

                action.accept(relatedFaction);
            }
        }
    }

    public void updateChunk(UUID factionId, int x, int z, String worldName, String serverName, boolean remove) {
        if (remove) {
            MineClans.getInstance().getClaimedChunks().unclaimChunk(x, z, worldName, serverName, false);
        } else {
            MineClans.getInstance().getClaimedChunks().claimChunk(factionId, x, z, worldName, serverName, false);
        }
    }
}
