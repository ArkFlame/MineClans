package com.arkflame.mineclans.hooks;

import java.util.function.Function;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.features.HomesFeature;
import com.arkflame.mineclans.features.PlaytimeFeature;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.tasks.PlaytimeTracker;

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
        return PlaytimeFeature.format(plugin.getMessages(), seconds);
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
            String value = FactionPlaceholders.resolve(identifier, new LiveFacts(player));
            return value == null ? NONE : value;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return NONE;
    }

    /**
     * Live values for one viewed player. Each lookup reads caches and starts async loads when
     * something is missing; a null result means "not loaded yet" and resolves to empty.
     */
    private final class LiveFacts implements FactionPlaceholders.PlaceholderFacts {
        private final Player player;
        private boolean loaded;
        private Faction faction;

        LiveFacts(Player player) {
            this.player = player;
        }

        /** The viewed player's clan from cache; starts a player preload when the player is not cached. */
        private Faction faction() {
            if (!loaded) {
                loaded = true;
                FactionPlayer factionPlayer = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
                if (factionPlayer == null) {
                    plugin.getFactionPlayerManager().preloadPlayerAsync(player.getUniqueId());
                } else {
                    faction = factionPlayer.getFactionIfCached();
                }
            }
            return faction;
        }

        private String withFaction(Function<Faction, String> read) {
            Faction current = faction();
            return current == null ? null : read.apply(current);
        }

        /** The clan this viewer's clan is focused on, or null when none is cached. */
        private Faction focused() {
            Faction current = faction();
            if (current == null) {
                return null;
            }
            Faction focused = plugin.getFactionManager().getFactionIfCached(current.getFocusedFaction());
            if (focused == null && current.getFocusedFaction() != null) {
                plugin.getFactionManager().preloadFactionAsync(current.getFocusedFaction());
            }
            return focused;
        }

        private String withFocused(Function<Faction, String> read) {
            Faction focused = focused();
            return focused == null ? null : read.apply(focused);
        }

        @Override
        public String eventName() {
            ClanEventScheduler scheduler = plugin.getClanEventScheduler();
            ClanEvent current = scheduler.getEvent();
            ClanEvent next = scheduler.getNextEvent();
            return current == null ? (next == null ? NONE : next.getName()) : current.getName();
        }

        @Override
        public String eventTimeLeft() {
            return plugin.getClanEventScheduler().getTimeLeftFormatted();
        }

        @Override
        public String playtime() {
            return playtimeText(player);
        }

        @Override
        public String leaderboard(int position) {
            Faction ranked = plugin.getLeaderboardManager().getFactionByPositionCached(position);
            if (ranked != null) {
                return ranked.getName();
            }
            plugin.getLeaderboardManager().preloadPosition(position);
            return null;
        }

        @Override
        public String name() {
            return withFaction(Faction::getName);
        }

        @Override
        public String displayName() {
            return withFaction(Faction::getDisplayName);
        }

        @Override
        public String tag() {
            // The short tag when set (and tags are enabled), otherwise the clan name.
            return withFaction(f -> plugin.getTagService().display(f));
        }

        @Override
        public String title() {
            // Reads the in-memory title cache. A miss starts one database-lane load and resolves to empty for now.
            return withFaction(f -> {
                AchievementRewardService rewards = plugin.getAchievementRewards();
                rewards.requestTitle(f.getId());
                return rewards.titleOf(f.getId());
            });
        }

        @Override
        public String prefix() {
            return withFaction(f -> ChatColor.GREEN + plugin.getChatSettings().roleSymbol(f.getRank(player.getUniqueId()))
                    + f.getDisplayName() + ChatColor.RESET + " ");
        }

        @Override
        public String online() {
            return withFaction(f -> String.valueOf(f.getOnlineMemberCount()));
        }

        @Override
        public String power() {
            // power.enabled=false: power is hidden, so the placeholder is the documented 0.
            return Faction.powerEnabled() ? withFaction(f -> Integer.toString(f.getPower())) : "0";
        }

        @Override
        public String maxPower() {
            return Faction.powerEnabled() ? withFaction(f -> Integer.toString(f.getMaxPower())) : "0";
        }

        @Override
        public String upgrades() {
            return withFaction(f -> Integer.toString(f.getUpgradeLevel(UpgradeType.MEMBER_CAP)
                    + f.getUpgradeLevel(UpgradeType.POWER_CAP)
                    + f.getUpgradeLevel(UpgradeType.CHEST_PAGES)));
        }

        @Override
        public String warps() {
            return withFaction(f -> {
                Integer warps = warpCounts.get(f.getId());
                if (warps == null || warps < 0) {
                    preloadWarps(f.getId());
                    return null;
                }
                return Integer.toString(warps);
            });
        }

        @Override
        public String owner() {
            return withFaction(f -> {
                FactionPlayer owner = plugin.getFactionPlayerManager().getIfCached(f.getOwner());
                if (owner == null) {
                    if (f.getOwner() != null) {
                        plugin.getFactionPlayerManager().preloadPlayerAsync(f.getOwner());
                    }
                    return null;
                }
                return owner.getName();
            });
        }

        @Override
        public String balance() {
            return withFaction(f -> String.valueOf(f.getBalance()));
        }

        @Override
        public String members() {
            return withFaction(f -> String.valueOf(f.getMembers().size()));
        }

        @Override
        public String level() {
            return withFaction(f -> Integer.toString(plugin.getClanLevelService().level(f)));
        }

        @Override
        public String levelXp() {
            return withFaction(f -> Long.toString(plugin.getClanLevelService().experience(f)));
        }

        @Override
        public String levelNext() {
            return withFaction(f -> Long.toString(plugin.getClanLevelService().nextLevelExperience(f)));
        }

        @Override
        public String upgradePoints() {
            return withFaction(f -> Integer.toString(plugin.getClanLevelService().upgradePoints(f)));
        }

        @Override
        public String questsCompleted() {
            return withFaction(f -> {
                int completed = 0;
                for (com.arkflame.mineclans.services.QuestService.Quest quest
                        : plugin.getQuestService().quests()) {
                    if (plugin.getQuestService().completed(f, quest)) {
                        completed++;
                    }
                }
                return Integer.toString(completed);
            });
        }

        @Override
        public String perksActive() {
            return withFaction(f -> Integer.toString(plugin.getPerkService().owned(f).size()));
        }

        @Override
        public String focusName() {
            return withFocused(Faction::getDisplayName);
        }

        @Override
        public String focusOnline() {
            return withFocused(f -> String.valueOf(f.getOnlineMemberCount()));
        }

        @Override
        public String homesCount() {
            return withFaction(f -> cachedCount("homes", f.getId(),
                    () -> plugin.getDatabaseProvider().getFactionDAO().getFeatures(f.getId(), "homes").size()));
        }

        @Override
        public String homesSlots() {
            return withFaction(f -> cachedCount("homes_slots", f.getId(), () -> HomesFeature.slotsFor(plugin, f)));
        }

        @Override
        public String bankLogEntries() {
            return withFaction(f -> cachedCount("banklog", f.getId(),
                    () -> plugin.getDatabaseProvider().getBankLogDAO().count(f.getId())));
        }

        @Override
        public String tasksCompleted() {
            return withFaction(f -> {
                com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals totals =
                        plugin.getTaskService().cached(f.getId());
                return totals == null ? null : Integer.toString(totals.tasks);
            });
        }

        @Override
        public String questProgress(String questId) {
            return withFaction(f -> {
                for (com.arkflame.mineclans.services.QuestService.Quest quest
                        : plugin.getQuestService().quests()) {
                    if (quest.id.equalsIgnoreCase(questId)) {
                        return Integer.toString(plugin.getQuestService().progress(f, quest));
                    }
                }
                return null;
            });
        }

        @Override
        public String questTarget(String questId) {
            return withFaction(f -> {
                for (com.arkflame.mineclans.services.QuestService.Quest quest
                        : plugin.getQuestService().quests()) {
                    if (quest.id.equalsIgnoreCase(questId)) {
                        return Integer.toString(quest.target);
                    }
                }
                return null;
            });
        }

        @Override
        public String upgradeLevel(UpgradeType type) {
            return withFaction(f -> Integer.toString(f.getUpgradeLevel(type)));
        }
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
            String relational = FactionPlaceholders.resolveRelational(identifier, new LiveRelational(viewer, target));
            return relational != null ? relational : onRequest(target, identifier);
        } catch (Exception e) {
            return "";
        }
    }

    /** Viewer-relative values for %rel_factions_*%; both players are preloaded when not cached. */
    private final class LiveRelational implements FactionPlaceholders.RelationalFacts {
        private final FactionPlayer targetPlayer;
        private final Faction faction;
        private final Faction viewerFaction;

        LiveRelational(Player viewer, Player target) {
            FactionPlayer targetCached = plugin.getFactionPlayerManager().getIfCached(target.getUniqueId());
            FactionPlayer viewerCached = viewer == null ? null
                    : plugin.getFactionPlayerManager().getIfCached(viewer.getUniqueId());
            if (targetCached == null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(target.getUniqueId());
            }
            if (viewerCached == null && viewer != null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(viewer.getUniqueId());
            }
            this.targetPlayer = targetCached;
            this.faction = targetCached == null ? null : targetCached.getFactionIfCached();
            this.viewerFaction = viewerCached == null ? null : viewerCached.getFactionIfCached();
        }

        @Override
        public String prefix() {
            if (faction == null) {
                return RelationType.NEUTRAL.getColor().toString();
            }
            String relationColor = relationColor(viewerFaction, faction);
            String stars = plugin.getChatSettings().roleSymbol(targetPlayer.getRank());
            return relationColor + stars + faction.getDisplayName() + ChatColor.RESET + " ";
        }

        @Override
        public String color() {
            if (viewerFaction == null || faction == null) {
                return "";
            }
            if (viewerFaction.isFocusedFaction(faction.getId())) {
                return ChatColor.LIGHT_PURPLE.toString();
            }
            RelationType relation = plugin.getFactionManager().getEffectiveRelation(viewerFaction, faction);
            return relation == RelationType.NEUTRAL ? "" : relation.getColor().toString();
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
