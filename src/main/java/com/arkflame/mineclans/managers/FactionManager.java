package com.arkflame.mineclans.managers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.chat.ChatChannel;
import com.arkflame.mineclans.chat.ChatFormat;
import com.arkflame.mineclans.chat.ChatSettings;
import com.arkflame.mineclans.chat.ClanChatHistory;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.services.LanguageService;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.LocationData;

public class FactionManager {
    /** The chat-history.yml feature key (clan chat kept in memory and shown on join). */
    static final String CHAT_HISTORY = "chat-history";

    /**
     * Upper bound for the faction caches. A public server can grow the caches
     * without limit because every lookup by name/ID inserts a new faction, so
     * idle clans without online members or claims are evicted past this size.
     */
    private static final int MAX_CACHED_FACTIONS = 4096;
    /** Entries inspected per eviction sweep to keep the cost bounded. */
    private static final int MAX_EVICTION_SCAN = 64;
    // Cache for factions by Name
    private Map<String, Faction> factionCacheByName = new ConcurrentHashMap<>();
    // Cache for factions by ID
    private Map<UUID, Faction> factionCacheByID = new ConcurrentHashMap<>();
    /**
     * Last score written per faction. Mutations that do not change the score
     * (renames, homes, ranks, relations) skip the extra score upsert and the
     * leaderboard position query.
     */
    private final Map<UUID, Double> savedScores = new ConcurrentHashMap<>();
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
            // An unloaded faction has no name yet; indexing it would file it under "Loading".
            // It is indexed by name on the cache() call that supplies the name.
            String key = faction.getNameIfKnown();
            if (key != null) {
                pendingNames.remove(key);
                factionCacheByName.put(key, faction);
            }
            if (faction.getId() != null) {
                pendingIds.remove(faction.getId());
                factionCacheByID.put(faction.getId(), faction);
                MineClans plugin = MineClans.getInstance();
                if (plugin != null && plugin.getTagService() != null) {
                    plugin.getTagService().applyTo(faction);
                }
            }
            evictIfOversized();
        }
        return faction;
    }

    /**
     * Drops idle clans once the cache exceeds its bound. Factions with online
     * members or claimed chunks are kept because both are hot lookups. Only a
     * small batch is inspected per insert so the cost stays bounded even when
     * every cached faction is currently active.
     */
    private void evictIfOversized() {
        int excess = factionCacheByID.size() - MAX_CACHED_FACTIONS;
        if (excess <= 0) {
            return;
        }
        MineClans plugin = MineClans.getInstance();
        ClaimedChunks claims = plugin == null ? null : plugin.getClaimedChunks();
        int inspected = 0;
        java.util.Iterator<Map.Entry<UUID, Faction>> iterator = factionCacheByID.entrySet().iterator();
        while (iterator.hasNext() && excess > 0 && inspected < MAX_EVICTION_SCAN) {
            inspected++;
            Faction cached = iterator.next().getValue();
            // Claims are a plain map lookup, unlike Bukkit.getPlayer which is not
            // safe from the database threads that call cache().
            if (claims != null && claims.getClaimedChunkCount(cached.getId()) > 0) {
                continue;
            }
            iterator.remove();
            if (cached.getNameIfKnown() != null) {
                factionCacheByName.remove(cached.getNameIfKnown(), cached);
            }
            savedScores.remove(cached.getId());
            excess--;
        }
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

    /**
     * Read-only snapshot of every cached clan that has a valid home. Built from the in-memory cache only, so it never
     * reads the database; used by the base-reveal hint on the timer path. The list is a copy.
     */
    public List<Faction> cachedFactionsWithHome() {
        List<Faction> homes = new ArrayList<>();
        for (Faction faction : factionCacheByID.values()) {
            LocationData home = faction.getHome();
            if (home != null && home.isValidLocation()) {
                homes.add(faction);
            }
        }
        return Collections.unmodifiableList(homes);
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
        // Release on the future, not in the body: a job dropped at shutdown never runs its body, so a finally there
        // would leave the name pending forever. A refusal that throws synchronously releases it here.
        try {
            databaseExecutor.run(() -> getFaction(key)).whenComplete((ignored, error) -> pendingNames.remove(key));
        } catch (RuntimeException refused) {
            pendingNames.remove(key);
        }
    }

    public void preloadFactionAsync(UUID id) {
        if (id == null || databaseExecutor == null) {
            return;
        }
        if (!pendingIds.add(id)) {
            return;
        }
        try {
            databaseExecutor.run(() -> getFaction(id)).whenComplete((ignored, error) -> pendingIds.remove(id));
        } catch (RuntimeException refused) {
            pendingIds.remove(id);
        }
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
            // insertOrUpdateFaction re-creates the row, so a queued save must not run after the clan is disbanded.
            UUID factionId = faction.getId();
            MineClans.getInstance().getDisbandTombstones().writeIfLive(factionId, () -> {
                MineClans.getInstance().getDatabaseProvider().getFactionDAO().insertOrUpdateFaction(faction);
                double score = faction.getScore();
                Double previous = savedScores.put(factionId, score);
                if (previous == null || Double.compare(previous, score) != 0) {
                    MineClans.getInstance().getScoreManager().updateScore(factionId, score);
                }
            });
        });
    }

    // Remove a faction from the database
    public void removeFactionFromDatabase(Faction faction) {
        databaseExecutor.runOrInline(() -> {
            com.arkflame.mineclans.providers.DatabaseProvider db = MineClans.getInstance().getDatabaseProvider();
            db.withTransaction(conn -> {
                com.arkflame.mineclans.providers.ClanDataPurge.purge(db, faction.getId());
                return null;
            });
            faction.disbandFaction();
        });
    }

    public void removeFactionFromCache(Faction faction) {
        Objects.requireNonNull(faction, "faction");
        UUID factionId = Objects.requireNonNull(faction.getId(), "faction.id");
        String factionName = faction.getNameIfKnown();
        faction.disbandFaction();
        if (factionName != null) {
            factionCacheByName.remove(factionName, faction);
        }
        factionCacheByID.remove(factionId, faction);
        savedScores.remove(factionId);
        MineClans plugin = MineClans.getInstance();
        if (plugin != null) {
            if (plugin.getQuestService() != null) {
                plugin.getQuestService().forget(factionId);
            }
            if (plugin.getPerkService() != null) {
                plugin.getPerkService().forget(factionId);
            }
            if (plugin.getClanLevelService() != null) {
                plugin.getClanLevelService().forget(factionId);
            }
        }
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
        savedScores.clear();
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
            MineClans releaseHost = MineClans.getInstance();
            if (releaseHost != null && releaseHost.getClaimedChunks() != null) {
                // Holograms shown for this clan's land are removed for every viewer.
                releaseHost.getClaimedChunks().notifyClanReleased(faction.getId());
            }
            if (faction.getNameIfKnown() != null) {
                factionCacheByName.remove(faction.getNameIfKnown(), faction);
            }
            factionCacheByID.remove(faction.getId());
            MineClans plugin = MineClans.getInstance();
            if (plugin != null && plugin.getTagService() != null) {
                plugin.getTagService().forget(faction.getId());
            }
            if (plugin != null && plugin.getWelcomeService() != null) {
                plugin.getWelcomeService().forget(faction.getId());
            }
            com.arkflame.mineclans.features.SlowChatFeature.forget(faction.getId());
            if (plugin != null && plugin.getWarService() != null) {
                plugin.getWarService().forgetFaction(faction.getId());
            }
            if (plugin != null && plugin.getClaimFlags() != null) {
                plugin.getClaimFlags().forgetFaction(faction.getId());
            }
            if (plugin != null && plugin.getRolesService() != null) {
                plugin.getRolesService().forgetFaction(faction.getId());
            }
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
        // The name may be held by this clan itself (a change of case only); another clan's name blocks the rename.
        Faction holder = getFactionIfCached(newName);
        if (faction == null || (holder != null && holder != faction)) {
            return false;
        }
        String oldName = faction.getNameIfKnown();
        faction.setName(newName);
        faction.setRenameCooldown();
        if (oldName != null) {
            factionCacheByName.remove(oldName.toLowerCase(Locale.ROOT), faction);
        }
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

    /**
     * True when moving {@code amount} into or out of a balance of {@code currentBalance} produces a different,
     * finite, non-negative balance. A tiny amount that floating point absorbs (1e-10 added to 1e12) does not
     * count: callers must refuse it before taking money from anyone.
     */
    public static boolean wouldChangeBalance(double currentBalance, double amount, boolean deposit) {
        if (!Double.isFinite(amount) || amount <= 0 || !Double.isFinite(currentBalance)) {
            return false;
        }
        double newBalance = currentBalance + (deposit ? amount : -amount);
        return Double.isFinite(newBalance) && newBalance >= 0 && newBalance != currentBalance;
    }

    private boolean changeBalance(UUID factionId, double amount, boolean deposit) {
        Faction faction = getFaction(factionId);
        if (faction == null) {
            return false;
        }
        synchronized (faction) {
            double currentBalance = faction.getBalance();
            if (!wouldChangeBalance(currentBalance, amount, deposit)) {
                return false;
            }
            faction.setBalance(currentBalance + (deposit ? amount : -amount));
            return true;
        }
    }

    public void sendFactionMessage(Faction faction, String message) {
        faction.sendMessage(message);
    }

    public void sendAllianceMessage(Faction faction, String message) {
        forEachRelatedFaction(faction, RelationType.ALLY, ally -> ally.sendMessage(message));
    }

    public void sendTruceMessage(Faction faction, String message) {
        faction.sendMessage(message);
        forEachRelatedFaction(faction, RelationType.TRUCE, truced -> truced.sendMessage(message));
    }

    /**
     * Localized clan or alliance line. Each recipient gets the chat.yml format for their own language. The
     * messages.yml prefix is used only when chat.yml does not configure the channel.
     *
     * @param roleSymbol the sender's colored role symbol, already resolved on the sending server
     */
    public void sendLocalizedChat(Faction faction, String senderName, String roleSymbol, String message,
            boolean alliance) {
        if (!alliance) {
            rememberClanChat(faction, senderName, roleSymbol, message);
        }
        deliverLocalizedChat(faction, senderName, roleSymbol, message, alliance);
    }

    /** Clan chat history: keeps the line in memory when chat-history.yml is on. Clan line only, never alliance. */
    private static void rememberClanChat(Faction faction, String senderName, String roleSymbol, String message) {
        MineClans plugin = MineClans.getInstance();
        ConfigService config = plugin == null ? null : plugin.getConfigService();
        if (faction == null || config == null || !config.isEnabled(CHAT_HISTORY)) {
            return;
        }
        plugin.getClanChatHistory().record(faction.getId(), senderName, roleSymbol, message, historySize(config),
                System.currentTimeMillis());
    }

    /** Lines kept per clan, clamped to 1 through 200 as chat-history.yml says. */
    static int historySize(ConfigService config) {
        return Math.max(1, Math.min(200, config.getInt(CHAT_HISTORY, "size", 30)));
    }

    /**
     * Shows a member the newest clan chat lines, in their own language, when they join. Does nothing when the
     * feature is off or the clan has no lines. Call on the member's thread.
     */
    public void replayClanChat(Player player, Faction faction) {
        MineClans plugin = MineClans.getInstance();
        ConfigService config = plugin == null ? null : plugin.getConfigService();
        if (player == null || faction == null || config == null || !config.isEnabled(CHAT_HISTORY)) {
            return;
        }
        int count = ClanChatHistory.replayCount(config.getInt(CHAT_HISTORY, "replay", 10), historySize(config));
        List<ClanChatHistory.Line> lines = plugin.getClanChatHistory().recent(faction.getId(), count);
        if (lines.isEmpty()) {
            return;
        }
        ConfigWrapper messages = plugin.getMessages(player);
        ChatColors.sendMessage(player, messages.getText("features.chat-history.header"));
        for (ClanChatHistory.Line line : lines) {
            ChatColors.sendMessage(player, localizedLine(ChatChannel.FACTION, player, faction, line.sender,
                    line.roleSymbol, line.message));
        }
        ChatColors.sendMessage(player, messages.getText("features.chat-history.footer"));
    }

    private void deliverLocalizedChat(Faction faction, String senderName, String roleSymbol, String message,
            boolean alliance) {
        ChatChannel channel = alliance ? ChatChannel.ALLIANCE : ChatChannel.FACTION;
        Consumer<Player> send = player -> ChatColors.sendMessage(player,
                localizedLine(channel, player, faction, senderName, roleSymbol, message));
        faction.forEachOnlinePlayer(send);
        if (alliance) forEachRelatedFaction(faction, RelationType.ALLY, ally -> ally.forEachOnlinePlayer(send));
    }

    /** Localized truce chat: the sender's clan keeps the clan line, truced clans get the truce line. */
    public void sendLocalizedTruceChat(Faction faction, String senderName, String roleSymbol, String message) {
        // Truce lines are not clan chat, so they are delivered without entering the clan chat history.
        deliverLocalizedChat(faction, senderName, roleSymbol, message, false);
        sendLocalizedTruceToRelatedFactions(faction, senderName, roleSymbol, message);
    }

    /**
     * Delivers a localized truce line to the truced clans of {@code faction} that live on this server. The sender's
     * own clan is not included: it is reached through the faction route.
     */
    public void sendLocalizedTruceToRelatedFactions(Faction faction, String senderName, String roleSymbol,
            String message) {
        Consumer<Player> send = player -> ChatColors.sendMessage(player,
                localizedLine(ChatChannel.TRUCE, player, faction, senderName, roleSymbol, message));
        forEachRelatedFaction(faction, RelationType.TRUCE, truced -> truced.forEachOnlinePlayer(send));
    }

    /** Plain truce line for the truced clans of {@code faction} on this server. Used by the Redis truce route. */
    public void sendTruceToRelatedFactions(Faction faction, String message) {
        forEachRelatedFaction(faction, RelationType.TRUCE, truced -> truced.sendMessage(message));
    }

    /** Builds one recipient's line from chat.yml for their language, or from messages.yml when chat.yml is silent. */
    private String localizedLine(ChatChannel channel, Player recipient, Faction faction, String senderName,
            String roleSymbol, String message) {
        MineClans plugin = MineClans.getInstance();
        LanguageService languages = plugin.getLanguages();
        ChatSettings settings = plugin.getChatSettings();
        String language = languages == null ? null : languages.codeFor(recipient.getUniqueId());
        String format = settings.localizedFormat(channel, language);
        if (format != null) {
            Map<String, String> values = new HashMap<>();
            values.put("prefix", settings.prefix(channel, language));
            values.put("role", roleSymbol == null ? "" : roleSymbol);
            values.put("player", senderName);
            values.put("clan", faction.getDisplayName());
            values.put("message", message);
            return ChatFormat.render(format, values);
        }
        String key;
        switch (channel) {
            case ALLIANCE:
                key = "factions.chat.prefix_alliance";
                break;
            case TRUCE:
                key = "factions.chat.prefix_truce";
                break;
            default:
                key = "factions.chat.prefix";
                break;
        }
        String prefix = plugin.getMessages(recipient).getText(key,
                "%player%", senderName, "%faction%", faction.getDisplayName());
        return prefix + message;
    }

    private void forEachRelatedFaction(Faction faction, RelationType type, Consumer<Faction> action) {
        Map<UUID, Relation> relations = faction.getRelations();
        for (Map.Entry<UUID, Relation> entry : relations.entrySet()) {
            UUID relatedFactionId = entry.getKey();
            Relation relation = entry.getValue();

            if (relation.getRelationType() == type) {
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
