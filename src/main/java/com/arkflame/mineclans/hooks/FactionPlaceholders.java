package com.arkflame.mineclans.hooks;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.arkflame.mineclans.services.UpgradeType;

/**
 * Pure placeholder-name to value table for %factions_*% and %rel_factions_*%.
 * Values come from a {@link PlaceholderFacts} source; the source returns null (or the
 * resolver maps it to empty) while data is not loaded yet. Unknown names resolve to null.
 */
final class FactionPlaceholders {
    static final String NONE = "";

    /** Read-only view of the values a placeholder can show. Implementations may trigger async loads. */
    interface PlaceholderFacts {
        String eventName();

        String eventTimeLeft();

        String playtime();

        String leaderboard(int position);

        String name();

        String displayName();

        String tag();

        String prefix();

        /** The achievement title the clan has earned, or empty. Defaulted so existing fakes keep compiling. */
        default String title() {
            return "";
        }

        String online();

        String power();

        String maxPower();

        String upgrades();

        String warps();

        String owner();

        String balance();

        String members();

        String level();

        String levelXp();

        String levelNext();

        String upgradePoints();

        String questsCompleted();

        String perksActive();

        String focusName();

        String focusOnline();

        String homesCount();

        String homesSlots();

        String bankLogEntries();

        /** Clan TASKS total (quests and events). Empty until the cache has loaded. */
        String tasksCompleted();

        String questProgress(String questId);

        String questTarget(String questId);

        String upgradeLevel(UpgradeType type);
    }

    /** Viewer-relative values used by %rel_factions_*%. */
    interface RelationalFacts {
        String prefix();

        String color();
    }

    private FactionPlaceholders() {
    }

    /**
     * Resolves a faction-scoped identifier (the part after "factions_").
     *
     * @return the value (possibly empty), or null when the identifier is not a known placeholder
     */
    static String resolve(String identifier, PlaceholderFacts facts) {
        if (identifier.startsWith("leaderboard_")) {
            int position;
            try {
                position = Integer.parseInt(identifier.substring("leaderboard_".length()));
            } catch (NumberFormatException e) {
                return NONE;
            }
            return orEmpty(facts.leaderboard(position));
        }
        String value = resolveExact(identifier, facts);
        if (value != null) {
            return value;
        }
        if (identifier.startsWith("quest_progress_")) {
            return orEmpty(facts.questProgress(identifier.substring("quest_progress_".length())));
        }
        if (identifier.startsWith("quest_target_")) {
            return orEmpty(facts.questTarget(identifier.substring("quest_target_".length())));
        }
        if (identifier.startsWith("upgrade_")) {
            UpgradeType type = upgradeType(identifier.substring("upgrade_".length()));
            if (type != null) {
                return orEmpty(facts.upgradeLevel(type));
            }
        }
        return null;
    }

    /** Resolves a viewer-relative identifier (the part after "rel_factions_"); null when unknown. */
    static String resolveRelational(String identifier, RelationalFacts facts) {
        switch (identifier) {
            case "prefix":
                return orEmpty(facts.prefix());
            case "color":
                return orEmpty(facts.color());
            default:
                return null;
        }
    }

    /** Every exact (non-prefixed) faction identifier, or null. */
    private static String resolveExact(String identifier, PlaceholderFacts f) {
        switch (identifier) {
            case "event_name":
                return orEmpty(f.eventName());
            case "event_time_left":
                return orEmpty(f.eventTimeLeft());
            case "playtime":
                return orEmpty(f.playtime());
            case "name":
                return orEmpty(f.name());
            case "displayname":
                return orEmpty(f.displayName());
            case "tag":
                return orEmpty(f.tag());
            case "prefix":
                return orEmpty(f.prefix());
            case "title":
                return orEmpty(f.title());
            case "online":
                return orEmpty(f.online());
            case "power":
                return orEmpty(f.power());
            case "power_max":
            case "max_power":
                return orEmpty(f.maxPower());
            case "upgrades":
                return orEmpty(f.upgrades());
            case "warps":
                return orEmpty(f.warps());
            case "owner":
                return orEmpty(f.owner());
            case "balance":
                return orEmpty(f.balance());
            case "members":
                return orEmpty(f.members());
            case "level":
                return orEmpty(f.level());
            case "level_xp":
                return orEmpty(f.levelXp());
            case "level_next":
                return orEmpty(f.levelNext());
            case "upgrade_points":
                return orEmpty(f.upgradePoints());
            case "quests_completed":
                return orEmpty(f.questsCompleted());
            case "perks_active":
                return orEmpty(f.perksActive());
            case "focus_name":
                return orEmpty(f.focusName());
            case "focus_online":
                return orEmpty(f.focusOnline());
            case "homes_count":
                return orEmpty(f.homesCount());
            case "homes_slots":
                return orEmpty(f.homesSlots());
            case "banklog_entries":
                return orEmpty(f.bankLogEntries());
            case "tasks_completed":
            case "tasks":
                return orEmpty(f.tasksCompleted());
            default:
                return null;
        }
    }

    /** Maps the suffix of upgrade_&lt;name&gt; to an upgrade type, case-insensitively; null when unknown. */
    static UpgradeType upgradeType(String key) {
        // values() clones the enum array on every call; the name index is built once instead.
        return UPGRADES_BY_NAME.get(key.toUpperCase(Locale.ROOT));
    }

    private static final Map<String, UpgradeType> UPGRADES_BY_NAME = new HashMap<>();

    static {
        for (UpgradeType type : UpgradeType.values()) {
            UPGRADES_BY_NAME.put(type.name(), type);
        }
    }

    private static String orEmpty(String value) {
        return value == null ? NONE : value;
    }
}
