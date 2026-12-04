package com.arkflame.mineclans.services;

import java.io.File;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

import org.bukkit.configuration.file.YamlConfiguration;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO;

/**
 * The unified clan TASKS counter: completed clan quests and event participation or wins all add to one per-clan total.
 * Writes run on the database executor and are idempotent per (clan, task type, task key, period). Reads for menus and
 * placeholders come from a cache that the executor keeps current, so the main thread never waits on SQL.
 */
public final class TaskService {
    public static final String FILE = "tasks.yml";
    static final String TYPE_QUEST = "quest";
    static final String TYPE_EVENT = "event";

    private final MineClans plugin;
    private volatile TaskRules.Weights weights = TaskRules.Weights.DEFAULT;
    private volatile TaskRules.Limits limits = TaskRules.Limits.DEFAULT;
    private volatile boolean enabled = true;
    private final Map<UUID, ClanTaskDAO.Totals> cache = new ConcurrentHashMap<>();

    public TaskService(MineClans plugin) {
        this.plugin = plugin;
        reload();
    }

    /** Re-reads tasks.yml. Missing keys keep the documented defaults. */
    public synchronized void reload() {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            plugin.saveResource(FILE, false);
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        enabled = config.getBoolean("enabled", true);
        weights = parse(config);
        limits = parseLimits(config);
    }

    /** Weights and per-type switches from a tasks.yml configuration. Pure apart from the Bukkit config reader. */
    static TaskRules.Weights parse(org.bukkit.configuration.Configuration config) {
        TaskRules.Weights defaults = TaskRules.Weights.DEFAULT;
        return TaskRules.Weights.of(
                config.getBoolean("quests.enabled", defaults.quests),
                config.getBoolean("events.enabled", defaults.events),
                config.getInt("quests.weight", defaults.questWeight),
                config.getInt("events.participation-weight", defaults.eventParticipation),
                config.getInt("events.win-weight", defaults.eventWin));
    }

    /** Per-period caps and the event minimum from a tasks.yml configuration. Missing keys mean the defaults. */
    static TaskRules.Limits parseLimits(org.bukkit.configuration.Configuration config) {
        TaskRules.Limits defaults = TaskRules.Limits.DEFAULT;
        return TaskRules.Limits.of(config.getInt("daily-cap", defaults.dailyCap),
                config.getInt("weekly-cap", defaults.weeklyCap),
                config.getInt("events.min-score", defaults.eventMinScore));
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Counts a completed clan quest. Safe from any thread; the write happens on the database executor. */
    public void recordQuest(UUID clanId, String questId, String periodKey) {
        if (!enabled || clanId == null) {
            return;
        }
        TaskRules.Credit credit = TaskRules.quest(weights);
        if (credit.isNone()) {
            return;
        }
        write(clanId, TYPE_QUEST, questId, periodKey, credit);
    }

    /**
     * Counts one event run for every clan that took part. {@code runKey} identifies the run (for example its start
     * time), so a second write for the same run does not count again. The winner is counted as a win even when it
     * did not score.
     */
    public void recordEvent(String eventName, String runKey, UUID winnerId, Set<UUID> participants) {
        recordEvent(eventName, runKey, winnerId, participants, null);
    }

    /**
     * As above, with each clan's points in the run. A clan under {@code events.min-score} gets no credit, not even
     * participation, and a winner under it gets no win. Null scores skip the minimum.
     */
    public void recordEvent(String eventName, String runKey, UUID winnerId, Set<UUID> participants,
            Map<UUID, Integer> scores) {
        if (!enabled || eventName == null || runKey == null) {
            return;
        }
        Set<UUID> clans = new java.util.HashSet<>(participants == null ? Collections.<UUID>emptySet() : participants);
        if (winnerId != null) {
            clans.add(winnerId);
        }
        int minScore = limits.eventMinScore;
        for (UUID clan : clans) {
            if (scores != null && !TaskRules.meetsMinScore(scores.getOrDefault(clan, 0), minScore)) {
                continue;
            }
            TaskRules.Credit credit = TaskRules.event(weights, true, clan.equals(winnerId));
            if (!credit.isNone()) {
                write(clan, TYPE_EVENT, eventName, runKey, credit);
            }
        }
    }

    private void write(UUID clanId, String type, String key, String periodKey, TaskRules.Credit credit) {
        TaskRules.Limits caps = limits;
        String taskKey = truncate(key, 96);
        String period = truncate(periodKey, 32);
        long now = System.currentTimeMillis();
        plugin.getDatabaseExecutor().supply(() -> {
            AtomicReference<ClanTaskDAO.Result> outcome = new AtomicReference<>();
            // A clan being disbanded must not be written back to life by a late completion.
            boolean live = plugin.getDisbandTombstones().writeIfLive(clanId, () -> outcome.set(
                    plugin.getDatabaseProvider().getClanTaskDAO().record(clanId, type, taskKey, period, credit, now,
                    caps.dailyCap, caps.weeklyCap)));
            if (live && outcome.get() != null) {
                cache.put(clanId, outcome.get().totals);
                if (outcome.get().added) {
                    // Debounced and safe from this lane: the tasks track of achievements.yml is checked after the change.
                    plugin.getAchievementRewards().scheduleEvaluation(clanId);
                }
            }
            return live;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not record clan task for " + clanId, error);
            return false;
        });
    }

    /** Last known total for a clan, or null before the first load. Starts a load when there is none. */
    public ClanTaskDAO.Totals cached(UUID clanId) {
        ClanTaskDAO.Totals known = cache.get(clanId);
        if (known == null) {
            refresh(clanId);
        }
        return known;
    }

    /** Loads a clan's totals on the database executor and caches them. */
    public void refresh(UUID clanId) {
        if (clanId == null) {
            return;
        }
        plugin.getDatabaseExecutor().supply(() -> plugin.getDatabaseProvider().getClanTaskDAO().load(clanId))
                .thenAccept(totals -> cache.put(clanId, totals))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "Could not load clan tasks for " + clanId, error);
                    return null;
                });
    }

    /** Drops a clan's cached totals (on disband). The rows themselves are removed by ClanDataPurge. */
    public void forget(UUID clanId) {
        cache.remove(clanId);
    }

    public void clear() {
        cache.clear();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
