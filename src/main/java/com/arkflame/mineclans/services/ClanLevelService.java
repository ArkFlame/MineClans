package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.configuration.ConfigurationSection;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.ClanLevelUpEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.ClanProgressDAO;

/**
 * Tracks clan experience and levels. Levels award member capacity bonuses,
 * unspent upgrade points and a one-off bank deposit, and therefore feed both
 * the upgrade system and the perks/quest rewards.
 */
public final class ClanLevelService {
    public static final String FEATURE = "levels";

    public static final class LevelDefinition {
        public final int number;
        public final long requiredXp;
        public final int memberBonus;
        public final int upgradePoints;
        public final double money;

        LevelDefinition(int number, long requiredXp, int memberBonus, int upgradePoints, double money) {
            this.number = number;
            this.requiredXp = requiredXp;
            this.memberBonus = memberBonus;
            this.upgradePoints = upgradePoints;
            this.money = money;
        }
    }

    private static final class Snapshot {
        volatile long experience;
        volatile int level;
        volatile int points;
        volatile boolean loaded;
        volatile int memberBonus;
        /** Experience collected since the last database write. */
        long pendingXp;
    }

    private final MineClans plugin;
    private final Map<UUID, Snapshot> levels = new ConcurrentHashMap<>();
    private final Map<UUID, Faction> factions = new ConcurrentHashMap<>();
    private volatile boolean enabled;
    private volatile List<LevelDefinition> definitions = Collections.emptyList();
    private volatile int killXp = 10;
    private volatile int blockXp = 1;
    private volatile int questXp = 25;

    public ClanLevelService(MineClans plugin) {
        this.plugin = plugin;
        reload();
    }

    public synchronized void reload() {
        ConfigService configs = plugin.getConfigService();
        enabled = configs == null || configs.isEnabled(FEATURE);
        killXp = configs == null ? 10 : configs.getInt(FEATURE, "xp.player-kill", 10);
        blockXp = configs == null ? 1 : configs.getInt(FEATURE, "xp.block-mine", 1);
        questXp = configs == null ? 25 : configs.getInt(FEATURE, "xp.quest", 25);
        ConfigurationSection section = configs == null ? null : configs.getSection(FEATURE, "levels");
        definitions = parseDefinitions(section);
    }

    /**
     * Parses the levels section. Keys that name the same level number ("1" and "01") keep only the first
     * entry, otherwise the member bonus would be counted twice. Sorted by required experience.
     */
    static List<LevelDefinition> parseDefinitions(ConfigurationSection section) {
        List<LevelDefinition> parsed = new ArrayList<>();
        if (section == null) {
            return parsed;
        }
        Set<Integer> seen = new HashSet<>();
        for (String key : section.getKeys(false)) {
            int number;
            try {
                number = Integer.parseInt(key);
            } catch (NumberFormatException ignored) {
                continue;
            }
            long required = section.getLong(key + ".required-xp", -1);
            if (number <= 0 || required <= 0 || !seen.add(number)) {
                continue;
            }
            parsed.add(new LevelDefinition(number, required,
                    Math.max(0, section.getInt(key + ".member-bonus", 0)),
                    Math.max(0, section.getInt(key + ".upgrade-points", 0)),
                    finiteNonNegative(section.getDouble(key + ".money", 0))));
        }
        parsed.sort((left, right) -> Long.compare(left.requiredXp, right.requiredXp));
        return parsed;
    }

    /**
     * Money read from configuration. NaN and infinite values become 0 so they can never reach a bank or wallet
     * (Math.max(0, NaN) is NaN and Math.max(0, +Infinity) is +Infinity, so they must be filtered explicitly).
     */
    static double finiteNonNegative(double value) {
        return Double.isFinite(value) && value > 0 ? value : 0D;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int killXp() {
        return killXp;
    }

    public int blockXp() {
        return blockXp;
    }

    public int questXp() {
        return questXp;
    }

    public int level(Faction faction) {
        return faction == null ? 0 : snapshot(faction.getId()).level;
    }

    public long experience(Faction faction) {
        return faction == null ? 0 : snapshot(faction.getId()).experience;
    }

    public int upgradePoints(Faction faction) {
        return faction == null ? 0 : snapshot(faction.getId()).points;
    }

    public int memberBonus(Faction faction) {
        return faction == null ? 0 : snapshot(faction.getId()).memberBonus;
    }

    /** Required experience to reach the next level, or -1 at the maximum. */
    public long nextLevelExperience(Faction faction) {
        if (faction == null) {
            return -1;
        }
        Snapshot snapshot = snapshot(faction.getId());
        for (LevelDefinition level : definitions) {
            if (level.number > snapshot.level) {
                return level.requiredXp;
            }
        }
        return -1;
    }

    private Snapshot snapshot(UUID id) {
        Snapshot snapshot = levels.get(id);
        if (snapshot == null) {
            snapshot = new Snapshot();
            levels.putIfAbsent(id, snapshot);
            snapshot = levels.get(id);
            preload(id, snapshot);
        }
        return snapshot;
    }

    private void preload(UUID id, Snapshot snapshot) {
        if (!enabled || snapshot.loaded) {
            return;
        }
        plugin.getDatabaseExecutor().supply(() -> plugin.getDatabaseProvider().getClanProgressDAO().load(id))
                .whenComplete((progress, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not load clan progress for " + id, error);
                        return;
                    }
                    synchronized (snapshot) {
                        if (!snapshot.loaded && progress != null) {
                            snapshot.experience = progress.experience;
                            snapshot.level = progress.level;
                            snapshot.points = progress.points;
                            snapshot.memberBonus = bonusFor(progress.level);
                            snapshot.loaded = true;
                        }
                    }
                });
    }

    private int bonusFor(int level) {
        int bonus = 0;
        for (LevelDefinition definition : definitions) {
            if (definition.number <= level) {
                bonus += definition.memberBonus;
            }
        }
        return bonus;
    }

    /**
     * Buffers experience in memory. Mining fires this for every block, so the
     * actual read-modify-write is flushed by {@link #flush()} instead of once
     * per event.
     */
    public void addExperience(Faction faction, long amount) {
        if (!enabled || faction == null || amount <= 0) {
            return;
        }
        Snapshot snapshot = levels.computeIfAbsent(faction.getId(), ignored -> new Snapshot());
        synchronized (snapshot) {
            snapshot.pendingXp += amount;
        }
        // Mining fires this per block: skip the map write when the faction is already tracked.
        if (factions.get(faction.getId()) != faction) {
            factions.put(faction.getId(), faction);
        }
    }

    /** Writes every buffered experience total. Safe to call from any thread. */
    public void flush() {
        if (!enabled) {
            return;
        }
        for (Map.Entry<UUID, Snapshot> entry : levels.entrySet()) {
            UUID id = entry.getKey();
            Snapshot snapshot = entry.getValue();
            Faction faction = factions.get(id);
            if (faction == null) {
                continue;
            }
            final long amount;
            synchronized (snapshot) {
                if (snapshot.pendingXp <= 0) {
                    continue;
                }
                amount = snapshot.pendingXp;
                snapshot.pendingXp = 0;
            }
            plugin.getDatabaseExecutor().run(() -> applyExperience(faction, id, amount)).exceptionally(error -> {
                synchronized (snapshot) {
                    snapshot.pendingXp += amount;
                }
                plugin.getLogger().log(Level.WARNING, "Could not save clan experience for " + id, error);
                return null;
            });
        }
    }

    /** Writes buffered experience immediately, used on plugin shutdown. */
    public void flushNow() {
        if (!enabled) {
            return;
        }
        for (Map.Entry<UUID, Snapshot> entry : levels.entrySet()) {
            Snapshot snapshot = entry.getValue();
            Faction faction = factions.get(entry.getKey());
            if (faction == null) {
                continue;
            }
            long amount;
            synchronized (snapshot) {
                amount = snapshot.pendingXp;
                snapshot.pendingXp = 0;
            }
            if (amount > 0) {
                try {
                    applyExperience(faction, entry.getKey(), amount);
                } catch (RuntimeException error) {
                    plugin.getLogger().log(Level.WARNING, "Could not flush clan experience", error);
                }
            }
        }
    }

    private void applyExperience(Faction faction, UUID id, long amount) {
        DisbandTombstones tombstones = plugin.getDisbandTombstones();
        if (tombstones.isDisbanded(id)) {
            return;
        }
        ClanProgressDAO dao = plugin.getDatabaseProvider().getClanProgressDAO();
        Snapshot snapshot = levels.computeIfAbsent(id, ignored -> new Snapshot());
        long experience;
        int level;
        int points;
        int bonus;
        List<LevelDefinition> gained = new ArrayList<>();
        boolean written;
        synchronized (snapshot) {
            ClanProgressDAO.Progress stored = snapshot.loaded
                    ? new ClanProgressDAO.Progress(snapshot.experience, snapshot.level, snapshot.points)
                    : dao.load(id);
            experience = Math.max(stored.experience, snapshot.experience) + amount;
            level = Math.max(stored.level, snapshot.level);
            points = Math.max(stored.points, snapshot.points);
            for (LevelDefinition definition : definitions) {
                if (definition.number > level && experience >= definition.requiredXp) {
                    level = definition.number;
                    points += definition.upgradePoints;
                    gained.add(definition);
                }
            }
            bonus = bonusFor(level);
            snapshot.experience = experience;
            snapshot.level = level;
            snapshot.points = points;
            snapshot.memberBonus = bonus;
            snapshot.loaded = true;
            // Skipped when the clan was marked for disbanding while this task waited: no row may come back.
            final long savedExperience = experience;
            final int savedLevel = level;
            final int savedPoints = points;
            written = tombstones.writeIfLive(id, () -> dao.save(id, savedExperience, savedLevel, savedPoints));
        }
        if (!written) {
            return;
        }
        if (!gained.isEmpty()) {
            for (LevelDefinition definition : gained) {
                EventDispatcher.fire(new ClanLevelUpEvent(faction, definition.number,
                        definition.upgradePoints, definition.money));
            }
            announce(faction, gained);
            AchievementRewardService.clanChanged(faction.getId());
        }
    }

    private void announce(Faction faction, List<LevelDefinition> gained) {
        LevelDefinition highest = gained.get(gained.size() - 1);
        double money = 0;
        for (LevelDefinition level : gained) {
            money += level.money;
        }
        if (money > 0) {
            // The bank deposit is a clan write too: it must not land on a clan that is being disbanded.
            final double bankMoney = money;
            plugin.getDisbandTombstones().writeIfLive(faction.getId(), () -> {
                plugin.getFactionManager().deposit(faction.getId(), bankMoney);
                plugin.getFactionManager().saveFactionToDatabase(faction);
            });
        }
        // Runs on the database thread: the message is sent on each player's region thread (Folia).
        faction.forEachOnlinePlayer(player -> MineClans.runForEntity(player, () -> {
            if (player.isOnline()) {
                player.sendMessage(plugin.getMessages(player).getText("features.levels.reached",
                        "%level%", Integer.toString(highest.number),
                        "%points%", Integer.toString(highest.upgradePoints)));
            }
        }));
        faction.invalidateMaxPower();
    }

    /** Adds raw upgrade points, used by quest rewards. Runs on the database thread. */
    public void addPoints(Faction faction, int amount) {
        if (!enabled || faction == null || amount <= 0) {
            return;
        }
        UUID id = faction.getId();
        plugin.getDatabaseExecutor().run(() -> grantPointsNow(id, amount)).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not save clan upgrade points for " + id, error);
            return null;
        });
    }

    /**
     * Spends upgrade points. Must be called on the database executor so the
     * read-modify-write is serialized with experience updates.
     */
    public boolean spendPoints(Faction faction, int amount) {
        if (!enabled || faction == null || amount <= 0) {
            return amount <= 0;
        }
        UUID id = faction.getId();
        DisbandTombstones tombstones = plugin.getDisbandTombstones();
        if (tombstones.isDisbanded(id)) {
            return false;
        }
        ClanProgressDAO dao = plugin.getDatabaseProvider().getClanProgressDAO();
        ClanProgressDAO.Progress stored = dao.load(id);
        Snapshot snapshot = levels.computeIfAbsent(id, ignored -> new Snapshot());
        synchronized (snapshot) {
            int current = Math.max(stored.points, snapshot.points);
            if (current < amount) {
                return false;
            }
            final int remaining = current - amount;
            final long experience = Math.max(stored.experience, snapshot.experience);
            final int level = Math.max(stored.level, snapshot.level);
            snapshot.points = remaining;
            snapshot.loaded = true;
            return tombstones.writeIfLive(id, () -> dao.save(id, experience, level, remaining));
        }
    }

    /**
     * Gives back points taken by {@link #spendPoints} when the purchase they paid for did not commit.
     * Must be called on the database executor.
     */
    public void restorePoints(Faction faction, int amount) {
        if (!enabled || faction == null || amount <= 0) {
            return;
        }
        grantPointsNow(faction.getId(), amount);
    }

    /** Adds points and writes them, unless the clan is marked for disbanding. Runs on the database thread. */
    private void grantPointsNow(UUID id, int amount) {
        DisbandTombstones tombstones = plugin.getDisbandTombstones();
        if (tombstones.isDisbanded(id)) {
            return;
        }
        ClanProgressDAO dao = plugin.getDatabaseProvider().getClanProgressDAO();
        ClanProgressDAO.Progress stored = dao.load(id);
        Snapshot snapshot = levels.computeIfAbsent(id, ignored -> new Snapshot());
        synchronized (snapshot) {
            final int points = Math.max(stored.points, snapshot.points) + amount;
            final long experience = Math.max(stored.experience, snapshot.experience);
            final int level = Math.max(stored.level, snapshot.level);
            snapshot.points = points;
            snapshot.loaded = true;
            tombstones.writeIfLive(id, () -> dao.save(id, experience, level, points));
        }
    }

    /** Drops cached state; the caller already removed the clan's rows. */
    public void forget(UUID factionId) {
        levels.remove(factionId);
        factions.remove(factionId);
    }

    public void clear() {
        levels.clear();
        factions.clear();
    }

    /** Gives a player the experience configured for the action. */
    public void awardKill(Faction faction) {
        addExperience(faction, killXp);
    }

    public void awardBlock(Faction faction) {
        addExperience(faction, blockXp);
    }

    public void awardQuest(Faction faction) {
        addExperience(faction, questXp);
    }
}
