package com.arkflame.mineclans.hooks;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.features.HomesFeature;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.tasks.PlaytimeTracker;
import com.arkflame.mineclans.utils.PlaytimeFormat;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.clip.placeholderapi.expansion.Relational;

public class MineClansPlaceholder extends PlaceholderExpansion implements Relational {
    private static final String NONE = "";
    /** Warp counts are cached per faction so the placeholder never blocks on SQL. */
    private static final int WARP_CACHE_LIMIT = 4096;
    private final Map<UUID, Integer> warpCounts = new ConcurrentHashMap<>();
    /** Cached per-clan counts (homes, bank log) keyed by kind and clan id; -1 while loading. */
    private final Map<String, Integer> featureCounts = new ConcurrentHashMap<>();
    private MineClans plugin;

    public MineClansPlaceholder(MineClans plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() {
        return false;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public String getIdentifier() {
        return "factions";
    }

    @Override
    public String getAuthor() {
        return "ArkFlame";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    /** Online time for %factions_playtime%; empty while the total loads or when playtime is off. */
    private String playtimeText(Player player) {
        PlaytimeTracker tracker = plugin.getPlaytimeTracker();
        if (tracker == null || !tracker.enabled()) {
            return NONE;
        }
        Long seconds = tracker.cachedTotal(player.getUniqueId());
        if (seconds == null) {
            return NONE;
        }
        return PlaytimeFormat.format(seconds,
                plugin.getMessages().getText("features.playtime.unit-day"),
                plugin.getMessages().getText("features.playtime.unit-hour"),
                plugin.getMessages().getText("features.playtime.unit-minute"),
                plugin.getMessages().getText("features.playtime.unit-second"));
    }

    @Override
    public String onPlaceholderRequest(Player player, String identifier) {
        String res = onPlaceholderRequest0(player, identifier);
        if (res == null) {
            return NONE;
        }
        return res;
    }

    public String onPlaceholderRequest0(Player player, String identifier) {
        if (player == null) {
            return NONE;
        }

        try {
            Player onlinePlayer = (Player) player;
            if (identifier.startsWith("leaderboard_")) {
                int position = Integer.parseInt(identifier.replace("leaderboard_", ""));
                Faction faction = MineClans.getInstance().getLeaderboardManager().getFactionByPositionCached(position);
                if (faction != null) {
                    return faction.getName();
                } else {
                    MineClans.getInstance().getLeaderboardManager().preloadPosition(position);
                    return NONE;
                }
            }

            ClanEventScheduler eventScheduler = plugin.getClanEventScheduler();
            ClanEvent currentEvent = eventScheduler.getEvent();
            ClanEvent nextEvent = eventScheduler.getNextEvent();

            switch (identifier) {
                case "event_name":
                    return currentEvent == null ? (nextEvent == null ? "" : nextEvent.getName())
                            : currentEvent.getName();
                case "event_time_left":
                    return eventScheduler.getTimeLeftFormatted();
                case "playtime":
                    return playtimeText(onlinePlayer);
                default:
                    break;
            }

            FactionPlayer factionPlayer = plugin.getFactionPlayerManager().getIfCached(onlinePlayer.getUniqueId());
            if (factionPlayer == null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(onlinePlayer.getUniqueId());
                return NONE;
            }
            Faction faction = factionPlayer.getFactionIfCached();

            if (faction == null) {
                return NONE;
            }

            Faction focusedFaction = plugin.getFactionManager().getFactionIfCached(faction.getFocusedFaction());
            if (focusedFaction == null && faction.getFocusedFaction() != null) {
                plugin.getFactionManager().preloadFactionAsync(faction.getFocusedFaction());
            }

            switch (identifier) {
                case "name":
                    return faction.getName();
                case "displayname":
                    return faction.getDisplayName();
                case "tag":
                    // The short tag when set (and tags are enabled), otherwise the clan name.
                    return plugin.getTagService().display(faction);
                case "prefix":
                    String stars = plugin.getChatSettings().roleSymbol(faction.getRank(player.getUniqueId()));
                    return ChatColor.GREEN + stars + faction.getDisplayName() + ChatColor.RESET + " ";
                case "online":
                    return String.valueOf(faction.getOnlineMemberCount());
                case "power":
                    return Integer.toString(faction.getPower());
                case "power_max":
                case "max_power":
                    return Integer.toString(faction.getMaxPower());
                case "upgrades":
                    return Integer.toString(faction.getUpgradeLevel(UpgradeType.MEMBER_CAP)
                            + faction.getUpgradeLevel(UpgradeType.POWER_CAP)
                            + faction.getUpgradeLevel(UpgradeType.CHEST_PAGES));
                case "warps": {
                    Integer warps = warpCounts.get(faction.getId());
                    if (warps == null || warps < 0) {
                        preloadWarps(faction.getId());
                        return NONE;
                    }
                    return Integer.toString(warps);
                }
                case "owner": {
                    FactionPlayer owner = plugin.getFactionPlayerManager().getIfCached(faction.getOwner());
                    if (owner == null) {
                        if (faction.getOwner() != null) {
                            plugin.getFactionPlayerManager().preloadPlayerAsync(faction.getOwner());
                        }
                        return NONE;
                    }
                    return owner.getName();
                }
                case "balance":
                    return String.valueOf(faction.getBalance());
                case "members":
                    return String.valueOf(faction.getMembers().size());
                case "level":
                    return Integer.toString(plugin.getClanLevelService().level(faction));
                case "level_xp":
                    return Long.toString(plugin.getClanLevelService().experience(faction));
                case "level_next":
                    return Long.toString(plugin.getClanLevelService().nextLevelExperience(faction));
                case "upgrade_points":
                    return Integer.toString(plugin.getClanLevelService().upgradePoints(faction));
                case "quests_completed": {
                    int completed = 0;
                    for (com.arkflame.mineclans.services.QuestService.Quest quest
                            : plugin.getQuestService().quests()) {
                        if (plugin.getQuestService().completed(faction, quest)) {
                            completed++;
                        }
                    }
                    return Integer.toString(completed);
                }
                case "perks_active":
                    return Integer.toString(plugin.getPerkService().owned(faction).size());
                case "focus_name":
                    return focusedFaction == null ? "" : focusedFaction.getDisplayName();
                case "focus_online":
                    return focusedFaction == null ? "" : String.valueOf(focusedFaction.getOnlineMemberCount());
                case "homes_count":
                    return cachedCount("homes", faction.getId(),
                            () -> plugin.getDatabaseProvider().getFactionDAO()
                                    .getFeatures(faction.getId(), "homes").size());
                case "homes_slots":
                    return cachedCount("homes_slots", faction.getId(),
                            () -> HomesFeature.slotsFor(plugin, faction));
                case "banklog_entries":
                    return cachedCount("banklog", faction.getId(),
                            () -> plugin.getDatabaseProvider().getBankLogDAO().count(faction.getId()));
                default:
                    break;
            }

            if (identifier.startsWith("quest_progress_")) {
                String id = identifier.substring("quest_progress_".length());
                for (com.arkflame.mineclans.services.QuestService.Quest quest
                        : plugin.getQuestService().quests()) {
                    if (quest.id.equalsIgnoreCase(id)) {
                        return Integer.toString(plugin.getQuestService().progress(faction, quest));
                    }
                }
                return NONE;
            }
            if (identifier.startsWith("quest_target_")) {
                String id = identifier.substring("quest_target_".length());
                for (com.arkflame.mineclans.services.QuestService.Quest quest
                        : plugin.getQuestService().quests()) {
                    if (quest.id.equalsIgnoreCase(id)) {
                        return Integer.toString(quest.target);
                    }
                }
                return NONE;
            }
            if (identifier.startsWith("upgrade_")) {
                UpgradeType type = upgradeType(identifier.substring("upgrade_".length()));
                if (type != null) {
                    return Integer.toString(faction.getUpgradeLevel(type));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return NONE;
    }

    /**
     * Returns a per-clan count that is loaded off the main thread. The first request
     * starts the load and returns an empty value; later requests return the cached number.
     */
    private String cachedCount(String kind, UUID factionId, java.util.function.IntSupplier loader) {
        String key = kind + ':' + factionId;
        Integer cached = featureCounts.get(key);
        if (cached != null) {
            return cached >= 0 ? Integer.toString(cached) : NONE;
        }
        if (featureCounts.size() >= WARP_CACHE_LIMIT) {
            featureCounts.clear();
        }
        featureCounts.put(key, -1);
        plugin.getDatabaseExecutor().supply(() -> loader.getAsInt())
                .whenComplete((count, error) -> {
                    if (error != null || count == null) {
                        featureCounts.remove(key);
                    } else {
                        featureCounts.put(key, count);
                    }
                });
        return NONE;
    }

    private static UpgradeType upgradeType(String key) {
        String normalized = key.toUpperCase(Locale.ROOT);
        for (UpgradeType type : UpgradeType.values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    /**
     * Loads the warp count off the main thread once and caches it; the next
     * placeholder request returns the cached value.
     */
    private void preloadWarps(UUID factionId) {
        if (factionId == null || warpCounts.containsKey(factionId)) {
            return;
        }
        // Disbanded clans never leave this map on their own; cap it and refill on demand.
        if (warpCounts.size() >= WARP_CACHE_LIMIT) {
            warpCounts.clear();
        }
        warpCounts.put(factionId, -1);
        plugin.getDatabaseExecutor().supply(() -> plugin.getDatabaseProvider().getFactionDAO()
                .getFeatures(factionId, "warps").size())
                .whenComplete((count, error) -> {
                    if (error != null || count == null) {
                        warpCounts.remove(factionId, -1);
                    } else {
                        warpCounts.put(factionId, count);
                    }
                });
    }

    /**
     * Drops cached warp counts; called when the expansion is unregistered.
     */
    public void clear() {
        warpCounts.clear();
    }

    @Override
    public String onPlaceholderRequest(Player viewer, Player target, String identifier) {
        if (target == null) {
            return "prefix".equals(identifier) ? RelationType.NEUTRAL.getColor().toString() : "";
        }
        try {
            FactionPlayer targetPlayer = plugin.getFactionPlayerManager().getIfCached(target.getUniqueId());
            FactionPlayer viewerPlayer = viewer == null ? null
                    : plugin.getFactionPlayerManager().getIfCached(viewer.getUniqueId());
            if (targetPlayer == null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(target.getUniqueId());
            }
            if (viewerPlayer == null && viewer != null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(viewer.getUniqueId());
            }
            Faction faction = targetPlayer == null ? null : targetPlayer.getFactionIfCached();
            Faction viewerFaction = viewerPlayer == null ? null : viewerPlayer.getFactionIfCached();
            switch (identifier) {
                case "prefix": {
                    if (faction == null) {
                        return RelationType.NEUTRAL.getColor().toString();
                    }
                    String relationColor = relationColor(viewerFaction, faction);
                    String stars = plugin.getChatSettings().roleSymbol(targetPlayer.getRank());
                    return relationColor + stars + faction.getDisplayName() + ChatColor.RESET + " ";
                }
                case "color": {
                    if (viewerFaction == null || faction == null) {
                        return "";
                    }
                    if (viewerFaction.isFocusedFaction(faction.getId())) {
                        return ChatColor.LIGHT_PURPLE.toString();
                    }
                    RelationType relation = plugin.getFactionManager().getEffectiveRelation(viewerFaction, faction);
                    return relation == RelationType.NEUTRAL ? "" : relation.getColor().toString();
                }
                default:
                    return onRequest(target, identifier);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private String relationColor(Faction viewerFaction, Faction targetFaction) {
        if (viewerFaction != null && viewerFaction.isFocusedFaction(targetFaction.getId())) {
            return ChatColor.LIGHT_PURPLE.toString();
        }
        RelationType relation = plugin.getFactionManager().getEffectiveRelation(viewerFaction, targetFaction);
        ChatColor color = relation.getColor();
        return color == null ? RelationType.NEUTRAL.getColor().toString() : color.toString();
    }
}
