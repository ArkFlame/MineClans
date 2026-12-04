package com.arkflame.mineclans.services;

import com.arkflame.mineclans.utils.MaterialFallbacks;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.QuestCompleteEvent;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.QuestDAO;

/**
 * Daily and weekly clan quests. Progress is buffered in memory and flushed to
 * SQL asynchronously; each period is keyed so a new day or week starts clean.
 */
public final class QuestService {
    public static final String FEATURE = "quests";

    public enum Period {
        DAILY("daily", "day"),
        WEEKLY("weekly", "week");

        final String section;
        final String label;

        Period(String section, String label) {
            this.section = section;
            this.label = label;
        }

        public String key() {
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            if (this == DAILY) {
                return today.toString();
            }
            WeekFields fields = WeekFields.ISO;
            return today.get(fields.weekBasedYear()) + "-W" + today.get(fields.weekOfWeekBasedYear());
        }
    }

    public static final class Quest {
        public final String id;
        public final Period period;
        public final String name;
        public final String description;
        public final String type;
        public final int target;
        public final double money;
        public final int xp;
        public final int points;
        public final int power;
        public final Map<Material, Integer> items;

        Quest(String id, Period period, String name, String description, String type, int target,
                double money, int xp, int points, int power, Map<Material, Integer> items) {
            this.id = id;
            this.period = period;
            this.name = name;
            this.description = description;
            this.type = type;
            this.target = target;
            this.money = money;
            this.xp = xp;
            this.points = points;
            this.power = power;
            this.items = items;
        }
    }

    private static final class Progress {
        /** Quest type to amount collected since the last flush. */
        final Map<String, Integer> pending = new ConcurrentHashMap<>();
        final Map<String, Integer> values = new ConcurrentHashMap<>();
        final Map<String, Boolean> rewarded = new ConcurrentHashMap<>();
        /** Period key each period was last loaded or advanced for. */
        final Map<Period, String> periods = new ConcurrentHashMap<>();
        volatile boolean loaded;
    }

    private final MineClans plugin;
    /** Replaced wholesale by reload(); read from the database thread, so never mutated in place. */
    private volatile Map<String, Quest> quests = Collections.emptyMap();
    private final Map<UUID, Progress> cache = new ConcurrentHashMap<>();
    private final Map<UUID, Faction> factions = new ConcurrentHashMap<>();
    private volatile boolean enabled;

    public QuestService(MineClans plugin) {
        this.plugin = plugin;
        reload();
    }

    public synchronized void reload() {
        ConfigService configs = plugin.getConfigService();
        enabled = configs == null || configs.isEnabled(FEATURE);
        Map<String, Quest> loaded = new LinkedHashMap<>();
        for (Period period : Period.values()) {
            ConfigurationSection section = configs == null ? null : configs.getSection(FEATURE, period.section);
            if (section == null) {
                continue;
            }
            for (String id : section.getKeys(false)) {
                Quest quest = parse(period, id, section.getConfigurationSection(id));
                if (quest != null) {
                    loaded.put(period.name().toLowerCase(Locale.ROOT) + ":" + id, quest);
                }
            }
        }
        quests = Collections.unmodifiableMap(loaded);
    }

    private Quest parse(Period period, String id, ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String type = section.getString("type", "").toLowerCase(Locale.ROOT).replace('_', '-');
        int target = Math.max(1, section.getInt("target", 1));
        if (!"block-mine".equals(type) && !"player-kill".equals(type) && !"deposit-money".equals(type)) {
            plugin.getLogger().warning("Ignoring quest " + id + ": unknown type " + type);
            return null;
        }
        Map<Material, Integer> items = new LinkedHashMap<>();
        for (Map<?, ?> entry : section.getMapList("rewards.items")) {
            Material material = MaterialFallbacks.lookup(String.valueOf(entry.get("material")), Material::matchMaterial);
            int amount = entry.get("amount") instanceof Number ? ((Number) entry.get("amount")).intValue() : 0;
            if (material != null && material != Material.AIR && amount > 0) {
                items.merge(material, amount, Integer::sum);
            }
        }
        return new Quest(id, period, section.getString("name", id), section.getString("description", ""), type,
                target, ClanLevelService.finiteNonNegative(section.getDouble("rewards.money", 0)),
                Math.max(0, section.getInt("rewards.xp", 0)), Math.max(0, section.getInt("rewards.points", 0)),
                Math.max(0, section.getInt("rewards.power", 0)), items);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<Quest> quests() {
        return Collections.unmodifiableList(new ArrayList<>(quests.values()));
    }

    public int progress(Faction faction, Quest quest) {
        Progress progress = faction == null ? null : cache.get(faction.getId());
        if (progress == null) {
            return 0;
        }
        return Math.min(quest.target, progress.values.getOrDefault(key(quest), 0));
    }

    public boolean completed(Faction faction, Quest quest) {
        return progress(faction, quest) >= quest.target;
    }

    public boolean rewarded(Faction faction, Quest quest) {
        Progress progress = faction == null ? null : cache.get(faction.getId());
        return progress != null && Boolean.TRUE.equals(progress.rewarded.get(key(quest)));
    }

    private static String key(Quest quest) {
        return quest.period.name().toLowerCase(Locale.ROOT) + ":" + quest.id;
    }

    /** Loads progress for a clan and lets the caller render the menu afterwards. */
    public void load(Faction faction, Runnable then) {
        if (!enabled || faction == null) {
            if (then != null) then.run();
            return;
        }
        UUID id = faction.getId();
        plugin.getDatabaseExecutor().run(() -> loadProgress(id)).whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not load quest progress for " + id, error);
            }
            if (then != null) {
                then.run();
            }
        });
    }

    private void loadProgress(UUID id) {
        Progress progress = cache.computeIfAbsent(id, ignored -> new Progress());
        Map<String, Integer> progressValues = new ConcurrentHashMap<>();
        Map<String, Boolean> rewardedValues = new ConcurrentHashMap<>();
        QuestDAO dao = plugin.getDatabaseProvider().getQuestDAO();
        for (Period period : Period.values()) {
            String prefix = period.name().toLowerCase(Locale.ROOT) + ":";
            for (Map.Entry<String, Integer> entry : dao.loadProgress(id, period.key()).entrySet()) {
                progressValues.put(prefix + entry.getKey(), entry.getValue());
            }
            for (Map.Entry<String, Boolean> entry : dao.loadClaimed(id, period.key()).entrySet()) {
                rewardedValues.put(prefix + entry.getKey(), entry.getValue());
            }
        }
        synchronized (progress) {
            progress.values.clear();
            progress.rewarded.clear();
            progress.periods.clear();
            for (Period period : Period.values()) {
                progress.periods.put(period, period.key());
            }
            progress.values.putAll(progressValues);
            progress.rewarded.putAll(rewardedValues);
            progress.loaded = true;
        }
    }

    /**
     * Buffers quest progress in memory. Mining fires this for every block, so
     * the buffered counters are persisted by {@link #flush()} rather than with
     * one database round trip per event.
     */
    public void addProgress(Faction faction, String type, int amount) {
        if (!enabled || faction == null || amount <= 0) {
            return;
        }
        UUID id = faction.getId();
        // Mining fires this per block: skip the map write when the faction is already tracked.
        if (factions.get(id) != faction) {
            factions.put(id, faction);
        }
        Progress progress = cache.computeIfAbsent(id, ignored -> new Progress());
        synchronized (progress) {
            progress.pending.merge(type, amount, Integer::sum);
        }
    }

    /** Persists buffered progress and grants finished quests. Any thread. */
    public void flush() {
        if (!enabled) {
            return;
        }
        for (Map.Entry<UUID, Progress> entry : cache.entrySet()) {
            UUID id = entry.getKey();
            Progress progress = entry.getValue();
            Map<String, Integer> pending = new HashMap<>();
            synchronized (progress) {
                if (progress.pending.isEmpty()) {
                    continue;
                }
                pending.putAll(progress.pending);
                progress.pending.clear();
            }
            Faction faction = factions.get(id);
            if (faction == null) {
                resetPending(progress, pending);
                continue;
            }
            submitBuffered(task -> plugin.getDatabaseExecutor().run(task::run),
                    () -> applyProgress(faction, id, pending)).exceptionally(error -> {
                resetPending(progress, pending);
                plugin.getLogger().log(Level.WARNING, "Could not save quest progress for " + id, error);
                return null;
            });
        }
    }

    /**
     * Submits a buffered write. A refusal that throws synchronously is turned into a failed future so the caller's
     * exceptionally handler restores the buffered amounts; before, the throw skipped that handler and the progress
     * was lost.
     */
    static CompletableFuture<Void> submitBuffered(Function<Runnable, CompletableFuture<Void>> submitter, Runnable write) {
        try {
            return submitter.apply(write);
        } catch (RuntimeException refused) {
            CompletableFuture<Void> failed = new CompletableFuture<>();
            failed.completeExceptionally(refused);
            return failed;
        }
    }

    /** Puts buffered amounts back when a write fails so nothing is lost. */
    private void resetPending(Progress progress, Map<String, Integer> pending) {
        synchronized (progress) {
            pending.forEach((type, amount) -> progress.pending.merge(type, amount, Integer::sum));
        }
    }

    private void applyProgress(Faction faction, UUID id, Map<String, Integer> pending) {
        Progress progress = cache.computeIfAbsent(id, ignored -> new Progress());
        if (!progress.loaded) {
            loadProgress(id);
        }
        QuestDAO dao = plugin.getDatabaseProvider().getQuestDAO();
        List<Quest> earned = new ArrayList<>();
        synchronized (progress) {
        Map<String, Quest> snapshot = quests;
        for (Map.Entry<String, Integer> entry : pending.entrySet()) {
            int amount = entry.getValue();
            for (Quest quest : snapshot.values()) {
                if (!quest.type.equals(entry.getKey())) {
                    continue;
                }
                String periodKey = quest.period.key();
                rollover(progress, quest.period, periodKey);
                String key = key(quest);
                int current = progress.values.getOrDefault(key, 0);
                int updated = Math.min(quest.target, current + amount);
                if (updated == current) {
                    continue;
                }
                progress.values.put(key, updated);
                boolean complete = updated >= quest.target;
                boolean alreadyRewarded = Boolean.TRUE.equals(progress.rewarded.get(key));
                dao.save(id, quest.id, periodKey, updated, complete, alreadyRewarded);
                if (complete && !alreadyRewarded) {
                    progress.rewarded.put(key, true);
                    dao.save(id, quest.id, periodKey, updated, true, true);
                    earned.add(quest);
                }
            }
        }
        }
        for (Quest quest : earned) {
            plugin.getTaskService().recordQuest(id, quest.id, quest.period.key());
            EventDispatcher.fire(new QuestCompleteEvent(faction, quest.id));
            reward(faction, quest);
        }
    }

    /**
     * Clears buffered progress when a daily or weekly period has rolled over.
     * Old rows stay in SQL under their own period key, so this never deletes
     * history.
     */
    private static void rollover(Progress progress, Period period, String periodKey) {
        String previous = progress.periods.get(period);
        if (periodKey.equals(previous)) {
            return;
        }
        synchronized (progress) {
            if (periodKey.equals(progress.periods.get(period))) {
                return;
            }
            String prefix = period.name().toLowerCase(Locale.ROOT) + ":";
            progress.values.keySet().removeIf(key -> key.startsWith(prefix));
            progress.rewarded.keySet().removeIf(key -> key.startsWith(prefix));
            progress.periods.put(period, periodKey);
        }
    }

    /** Rewards run on the database thread: no Bukkit API that requires the main thread. */
    private void reward(Faction faction, Quest quest) {
        if (quest.money > 0) {
            plugin.getFactionManager().deposit(faction.getId(), quest.money);
            plugin.getFactionManager().saveFactionToDatabase(faction);
        }
        if (quest.xp > 0) {
            plugin.getClanLevelService().addExperience(faction, quest.xp);
        }
        if (quest.points > 0) {
            plugin.getClanLevelService().addPoints(faction, quest.points);
        }
        if (quest.power > 0) {
            for (UUID member : faction.getMembers()) {
                com.arkflame.mineclans.models.FactionPlayer profile = plugin.getAPI()
                        .getFactionPlayer(member);
                if (profile != null) {
                    plugin.getAPI().updatePower(profile, quest.power, true);
                }
            }
        }
        final List<ItemStack> loot = new ArrayList<>();
        quest.items.forEach((material, count) -> {
            for (int size : splitIntoStacks(count, material.getMaxStackSize())) {
                loot.add(new ItemStack(material, size));
            }
        });
        // Player, inventory and world calls must run on the player's own region thread (Folia).
        faction.forEachOnlinePlayer(player -> MineClans.runForEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            player.sendMessage(plugin.getMessages(player).getText("features.quests.completed",
                    "%quest%", quest.name, "%reward%", describe(quest)));
            give(player, loot);
        }));
    }

    private String describe(Quest quest) {
        StringBuilder builder = new StringBuilder();
        if (quest.money > 0) builder.append(quest.money).append(" money");
        if (quest.points > 0) builder.append(builder.length() == 0 ? "" : ", ").append(quest.points).append(" points");
        if (quest.xp > 0) builder.append(builder.length() == 0 ? "" : ", ").append(quest.xp).append(" XP");
        if (quest.power > 0) builder.append(builder.length() == 0 ? "" : ", ").append(quest.power).append(" power");
        return builder.length() == 0 ? "progress" : builder.toString();
    }

    private void give(Player player, List<ItemStack> loot) {
        for (ItemStack item : loot) {
            for (ItemStack overflow : player.getInventory().addItem(item).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), overflow);
            }
        }
    }

    public void forget(UUID factionId) {
        cache.remove(factionId);
        factions.remove(factionId);
    }

    public void clear() {
        cache.clear();
        factions.clear();
    }

    /**
     * Splits a reward count into stack sizes that never exceed the material's maximum stack size, so a
     * reward of 100 items of a 64-stack material becomes 64 + 36 instead of being clamped to 64.
     */
    static List<Integer> splitIntoStacks(int count, int maxStack) {
        List<Integer> sizes = new ArrayList<>();
        int stack = Math.max(1, maxStack);
        for (int left = Math.max(0, count); left > 0; left -= stack) {
            sizes.add(Math.min(left, stack));
        }
        return sizes;
    }
}
