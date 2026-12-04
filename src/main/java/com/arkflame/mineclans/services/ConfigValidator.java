package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import com.arkflame.mineclans.utils.SoundUtil;

/**
 * Validates the per-feature configuration files before they are handed to the
 * rest of the plugin. Invalid values are reported and replaced with the
 * bundled defaults in memory so a broken file never prevents startup or a
 * reload.
 */
public final class ConfigValidator {
    public static final class Issue {
        public final String file;
        public final String key;
        public final String message;

        public Issue(String file, String key, String message) {
            this.file = file;
            this.key = key;
            this.message = message;
        }

        @Override
        public String toString() {
            return file + " key '" + key + "': " + message;
        }
    }

    private ConfigValidator() {
    }

    public static List<Issue> validate(String file, YamlConfiguration config, ConfigurationSection defaults) {
        if (config == null) {
            return Collections.emptyList();
        }
        List<Issue> issues = new ArrayList<>();
        String feature = featureName(file);
        validateBoolean(config, defaults, file, "enabled", issues);
        validateFeatureKeys(feature, config, defaults, file, issues);
        return issues;
    }

    /** Lower-case feature name of a config file, without the .yml extension. */
    static String featureName(String file) {
        String feature = file.toLowerCase(Locale.ROOT);
        if (feature.endsWith(".yml")) {
            feature = feature.substring(0, feature.length() - 4);
        }
        return feature;
    }

    /** Checks the keys that belong to one feature. Unknown features have no extra keys. */
    private static void validateFeatureKeys(String feature, YamlConfiguration config,
            ConfigurationSection defaults, String file, List<Issue> issues) {
        switch (feature) {
            case "general":
                nonNegativeNumber(config, defaults, file, "home-warmup-seconds", 10, issues);
                nonNegativeSection(config, defaults, file, "score-weights", issues);
                break;
            case "database":
                validateDatabase(config, defaults, file, issues);
                break;
            case "redis":
                port(config, defaults, file, "port", 6379, issues);
                break;
            case "claims":
                nonNegativeNumber(config, defaults, file, "warmup", 10, issues);
                positiveNumber(config, defaults, file, "particle-density", 0.5, issues);
                positiveNumber(config, defaults, file, "view-distance-chunks", 1, issues);
                positiveNumber(config, defaults, file, "max-points-per-player", 400, issues);
                positiveNumber(config, defaults, file, "particle-refresh-ticks", 20, issues);
                break;
            case "power":
                positiveNumberList(config, defaults, file, "max-power-permissions", issues);
                positiveNumberList(config, defaults, file, "power-multipliers", issues);
                break;
            case "events":
                positiveNumber(config, defaults, file, "interval", 25, issues);
                positiveNumber(config, defaults, file, "time-limit", 5, issues);
                break;
            case "buffs":
                validateBuffs(config, defaults, file, issues);
                break;
            case "upgrades":
                validateUpgrades(config, defaults, file, issues);
                break;
            case "holograms":
                validateHolograms(config, defaults, file, issues);
                break;
            case "menus":
                validateMenus(config, defaults, file, issues);
                break;
            case "sounds":
                for (String cue : SOUND_CUES) {
                    validateSound(config, defaults, file, "sounds." + cue, issues);
                }
                break;
            case "invite-expiry":
                positiveNumber(config, defaults, file, "duration-minutes", 1440, issues);
                break;
            case "disband-confirm":
                positiveNumber(config, defaults, file, "window-seconds", 30, issues);
                break;
            case "quests":
                validateQuests(config, defaults, file, issues);
                break;
            case "perks":
                validatePerks(config, defaults, file, issues);
                break;
            case "levels":
                positiveNumber(config, defaults, file, "xp.player-kill", 10, issues);
                positiveNumber(config, defaults, file, "xp.block-mine", 1, issues);
                positiveNumber(config, defaults, file, "xp.quest", 25, issues);
                break;
            case "language":
                validateBoolean(config, defaults, file, "auto-detect", issues);
                break;
            case "protection":
                for (String relation : new String[] {"ally", "truce"}) {
                    for (String capability : new String[] {"build", "break", "interact", "container-access"}) {
                        validateBoolean(config, defaults, file, relation + "." + capability, issues);
                    }
                }
                break;
            case "webhook":
                nonNegativeNumber(config, defaults, file, "rate-limit-seconds", 2, issues);
                positiveNumber(config, defaults, file, "queue-limit", 64, issues);
                positiveNumber(config, defaults, file, "timeout-seconds", 5, issues);
                break;
            default:
                break;
        }
    }

    private static void validateQuests(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        for (String section : new String[] {"daily", "weekly"}) {
            ConfigurationSection quests = config.getConfigurationSection(section);
            if (quests == null) {
                continue;
            }
            for (String id : quests.getKeys(false)) {
                String path = section + "." + id;
                Object type = config.get(path + ".type");
                if (type != null && !"block-mine".equals(String.valueOf(type))
                        && !"player-kill".equals(String.valueOf(type))
                        && !"deposit-money".equals(String.valueOf(type))) {
                    issue(config, defaults, file, path + ".type", "unknown quest type '" + type + "'", null, issues);
                }
                positiveNumber(config, defaults, file, path + ".target", 1, issues);
                nonNegativeNumber(config, defaults, file, path + ".rewards.money", 0, issues);
                nonNegativeNumber(config, defaults, file, path + ".rewards.xp", 0, issues);
                nonNegativeNumber(config, defaults, file, path + ".rewards.points", 0, issues);
            }
        }
    }

    private static void validatePerks(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        ConfigurationSection perks = config.getConfigurationSection("perks");
        if (perks == null) {
            return;
        }
        for (String key : perks.getKeys(false)) {
            String path = "perks." + key;
            Object material = config.get(path + ".material");
            if (material != null && Material.matchMaterial(String.valueOf(material)) == null) {
                issue(config, defaults, file, path + ".material", "unknown material '" + material + "'", null, issues);
            }
            nonNegativeNumber(config, defaults, file, path + ".price", 0, issues);
            positiveNumber(config, defaults, file, path + ".duration-minutes", 60, issues);
            Object effects = config.get(path + ".effects");
            if (effects instanceof List) {
                int index = 0;
                for (Object effect : (List<?>) effects) {
                    if (!validPerkEffect(effect)) {
                        issue(config, defaults, file, path + ".effects." + index,
                                "expected TYPE,AMPLIFIER, got '" + effect + "'", null, issues);
                    }
                    index++;
                }
            } else if (effects != null) {
                issue(config, defaults, file, path + ".effects", "expected a list", null, issues);
            }
        }
        positiveNumber(config, defaults, file, "apply-interval-seconds", 5, issues);
    }

    private static boolean validPerkEffect(Object value) {
        if (value == null) {
            return false;
        }
        String[] parts = String.valueOf(value).split(",");
        if (parts.length < 2 || parts[0].trim().isEmpty()) {
            return false;
        }
        try {
            return Integer.parseInt(parts[1].trim()) >= 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static void validateDatabase(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        Object type = config.get("type");
        if (type != null && !"SQLITE".equalsIgnoreCase(String.valueOf(type))
                && !"MYSQL".equalsIgnoreCase(String.valueOf(type))) {
            issue(config, defaults, file, "type", "expected SQLITE or MYSQL, got " + type, "SQLITE", issues);
        }
        port(config, defaults, file, "mysql.port", 3306, issues);
        positiveNumber(config, defaults, file, "mysql.pool-size", 10, issues);
        nonNegativeNumber(config, defaults, file, "shutdown-wait-seconds", 10, issues);
    }

    private static void validateHolograms(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        positiveNumber(config, defaults, file, "duration-ticks", 100, issues);
        nonNegativeNumber(config, defaults, file, "throttle-seconds", 5, issues);
        finiteNumber(config, defaults, file, "height-offset", 1.0, issues);
        nonNegativeNumber(config, defaults, file, "max-vertical-distance", 6.0, issues);
        nonNegativeNumber(config, defaults, file, "max-horizontal-distance", 12.0, issues);
        Object lines = config.get("lines");
        if (lines != null && !(lines instanceof List)) {
            issue(config, defaults, file, "lines", "expected a list of strings", null, issues);
        }
    }

    private static void validateMenus(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        ConfigurationSection menus = config.getConfigurationSection("menus");
        if (menus == null) {
            return;
        }
        for (String menu : menus.getKeys(false)) {
            ConfigurationSection section = menus.getConfigurationSection(menu);
            if (section == null) {
                continue;
            }
            Object rows = section.get("rows");
            if (rows != null && (!(rows instanceof Number) || ((Number) rows).intValue() < 1
                    || ((Number) rows).intValue() > 6)) {
                issue(config, defaults, file, "menus." + menu + ".rows", "expected a row count from 1 to 6, got "
                        + rows, 5, issues);
            }
        }
    }

    private static final String[] SOUND_CUES = {"info", "claim-enter", "menu-click", "menu-open", "claim", "unclaim",
            "invite", "upgrade-success", "upgrade-fail", "teleport-countdown", "kick"};

    private static void validateSound(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, List<Issue> issues) {
        Object sound = config.get(path + ".sound");
        if (sound != null && SoundUtil.resolve(String.valueOf(sound)) == null) {
            issue(config, defaults, file, path + ".sound", "unknown sound '" + sound + "'", null, issues);
        }
        nonNegativeNumber(config, defaults, file, path + ".volume", 1.0, issues);
        nonNegativeNumber(config, defaults, file, path + ".pitch", 1.0, issues);
    }

    private static void validateBuffs(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        ConfigurationSection buffs = config.getConfigurationSection("custom-buffs");
        if (buffs == null) {
            return;
        }
        for (String name : buffs.getKeys(false)) {
            String path = "custom-buffs." + name;
            Object material = config.get(path + ".material");
            if (material != null && Material.matchMaterial(String.valueOf(material)) == null) {
                issue(config, defaults, file, path + ".material", "unknown material '" + material + "'", null, issues);
            }
            nonNegativeNumber(config, defaults, file, path + ".price", 0, issues);
            nonNegativeNumber(config, defaults, file, path + ".slot", 0, issues);
            Object effects = config.get(path + ".effects");
            if (effects instanceof List) {
                int index = 0;
                for (Object effect : (List<?>) effects) {
                    if (!validEffect(effect)) {
                        issue(config, defaults, file, path + ".effects." + index,
                                "expected TYPE,AMPLIFIER,DURATION_SECONDS, got '" + effect + "'", null, issues);
                    }
                    index++;
                }
            } else if (effects != null) {
                issue(config, defaults, file, path + ".effects", "expected a list", null, issues);
            }
        }
    }

    private static boolean validEffect(Object value) {
        if (value == null) {
            return false;
        }
        String[] parts = String.valueOf(value).split(",");
        if (parts.length != 3 || parts[0].trim().isEmpty()) {
            return false;
        }
        try {
            return Integer.parseInt(parts[1].trim()) >= 0 && Integer.parseInt(parts[2].trim()) > 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static void validateUpgrades(YamlConfiguration config, ConfigurationSection defaults, String file,
            List<Issue> issues) {
        positiveNumber(config, defaults, file, "base_member_cap", 5, issues);
        for (UpgradeType type : UpgradeType.values()) {
            validateUpgradeLevels(config, defaults, file, type, issues);
        }
    }

    /** Checks one upgrade's level list. A broken upgrade is reset to its bundled section as a whole. */
    private static void validateUpgradeLevels(YamlConfiguration config, ConfigurationSection defaults, String file,
            UpgradeType type, List<Issue> issues) {
        String path = "upgrades." + type.key() + ".levels";
        Object raw = config.get(path);
        if (!(raw instanceof List) || ((List<?>) raw).isEmpty()) {
            issue(config, defaults, file, path, "missing upgrade levels", null, issues);
            copySection(config, defaults, "upgrades." + type.key());
            return;
        }
        int previous = type == UpgradeType.CHEST_PAGES ? 1 : 0;
        int index = 0;
        for (Object level : (List<?>) raw) {
            int value = validateLevel(config, defaults, file, path + "." + index, level, previous, issues);
            if (value < 0) {
                copySection(config, defaults, "upgrades." + type.key());
                return;
            }
            previous = value;
            index++;
        }
    }

    /** Returns the level's value when it is valid, or -1 after reporting the first problem found. */
    private static int validateLevel(YamlConfiguration config, ConfigurationSection defaults, String file,
            String levelPath, Object level, int previous, List<Issue> issues) {
        if (!(level instanceof Map)) {
            issue(config, defaults, file, levelPath, "expected a mapping", null, issues);
            return -1;
        }
        Map<?, ?> entry = (Map<?, ?>) level;
        int value = integer(entry.get("value"), -1);
        if (value <= previous) {
            issue(config, defaults, file, levelPath + ".value",
                    "must be greater than " + previous + ", got " + entry.get("value"), null, issues);
            return -1;
        }
        Map<?, ?> requirements = map(entry.get("requirements"));
        Object money = requirements.get("money");
        if (money != null && (!(money instanceof Number) || number(money, -1) < 0)) {
            issue(config, defaults, file, levelPath + ".requirements.money",
                    "expected a non-negative number, got " + money, null, issues);
            return -1;
        }
        Object minimumMembers = requirements.get("min_members");
        Object minimumKills = requirements.get("min_kills");
        Object minimumTasks = requirements.get("tasks");
        if (minimumMembers != null && (!(minimumMembers instanceof Number)
                || integer(minimumMembers, -1) < 0)
                || minimumKills != null && (!(minimumKills instanceof Number)
                        || integer(minimumKills, -1) < 0)
                || minimumTasks != null && (!(minimumTasks instanceof Number)
                        || integer(minimumTasks, -1) < 0)) {
            issue(config, defaults, file, levelPath + ".requirements",
                    "member, kill and task requirements must be non-negative integers", null, issues);
            return -1;
        }
        Object items = requirements.get("items");
        if (items != null && !(items instanceof List)) {
            issue(config, defaults, file, levelPath + ".requirements.items", "expected a list", null, issues);
            return -1;
        }
        if (items instanceof List && !validateItems(config, defaults, file, levelPath, (List<?>) items, issues)) {
            return -1;
        }
        return value;
    }

    /** Checks each item requirement of one level. Returns false after reporting the first problem. */
    private static boolean validateItems(YamlConfiguration config, ConfigurationSection defaults, String file,
            String levelPath, List<?> items, List<Issue> issues) {
        int itemIndex = 0;
        for (Object item : items) {
            Map<?, ?> requirement = map(item);
            String materialPath = levelPath + ".requirements.items." + itemIndex + ".material";
            Object material = requirement.get("material");
            int amount = integer(requirement.get("amount"), -1);
            if (material == null || Material.matchMaterial(String.valueOf(material)) == null
                    || Material.matchMaterial(String.valueOf(material)) == Material.AIR || amount <= 0) {
                issue(config, defaults, file, materialPath,
                        "unknown material or non-positive amount '" + material + "'", null, issues);
                return false;
            }
            Object customModelData = requirement.get("custom-model-data");
            Object name = requirement.get("name");
            Object lore = requirement.get("lore-contains");
            if (customModelData != null && (!(customModelData instanceof Number)
                    || integer(customModelData, -1) < 0)
                    || name != null && !(name instanceof String)
                    || lore != null && !(lore instanceof String)) {
                issue(config, defaults, file, levelPath + ".requirements.items." + itemIndex,
                        "name and lore-contains must be text, custom-model-data a non-negative integer",
                        null, issues);
                return false;
            }
            itemIndex++;
        }
        return true;
    }

    private static void validateBoolean(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, List<Issue> issues) {
        Object value = config.get(path);
        if (value != null && !(value instanceof Boolean)) {
            issue(config, defaults, file, path, "expected true or false, got " + value, true, issues);
        }
    }

    private static void positiveNumber(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, Object fallback, List<Issue> issues) {
        Object value = config.get(path);
        if (value == null) {
            return;
        }
        if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue())
                || ((Number) value).doubleValue() <= 0) {
            issue(config, defaults, file, path, "expected a positive number, got " + value, fallback, issues);
        }
    }

    private static void finiteNumber(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, Object fallback, List<Issue> issues) {
        Object value = config.get(path);
        if (value == null) {
            return;
        }
        if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue())) {
            issue(config, defaults, file, path, "expected a finite number, got " + value, fallback, issues);
        }
    }

    private static void nonNegativeNumber(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, Object fallback, List<Issue> issues) {
        Object value = config.get(path);
        if (value == null) {
            return;
        }
        if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue())
                || ((Number) value).doubleValue() < 0) {
            issue(config, defaults, file, path, "expected a non-negative number, got " + value, fallback, issues);
        }
    }

    private static void port(YamlConfiguration config, ConfigurationSection defaults, String file, String path,
            Object fallback, List<Issue> issues) {
        Object value = config.get(path);
        if (value == null) {
            return;
        }
        if (!(value instanceof Number) || ((Number) value).doubleValue() != (int) ((Number) value).doubleValue()
                || (int) ((Number) value).doubleValue() < 1 || (int) ((Number) value).doubleValue() > 65535) {
            issue(config, defaults, file, path, "expected a port between 1 and 65535, got " + value, fallback, issues);
        }
    }

    private static void positiveNumberList(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, List<Issue> issues) {
        Object value = config.get(path);
        if (value == null) {
            return;
        }
        if (!(value instanceof List)) {
            issue(config, defaults, file, path, "expected a list of positive numbers", null, issues);
            return;
        }
        for (Object element : (List<?>) value) {
            if (!(element instanceof Number) || !Double.isFinite(((Number) element).doubleValue())
                    || ((Number) element).doubleValue() <= 0) {
                issue(config, defaults, file, path, "expected a list of positive numbers, got " + element, null, issues);
                return;
            }
        }
    }

    private static void nonNegativeSection(YamlConfiguration config, ConfigurationSection defaults, String file,
            String path, List<Issue> issues) {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            nonNegativeNumber(config, defaults, file, path + "." + key, 0, issues);
        }
    }

    private static void copySection(YamlConfiguration config, ConfigurationSection defaults, String path) {
        config.set(path, null);
        if (defaults == null) {
            return;
        }
        ConfigurationSection section = defaults.getConfigurationSection(path);
        if (section == null) {
            if (defaults.contains(path)) {
                config.set(path, defaults.get(path));
            }
            return;
        }
        ConfigurationSection destination = config.createSection(path);
        for (String key : section.getKeys(false)) {
            copy(section, key, destination, key);
        }
    }

    private static void copy(ConfigurationSection source, String oldPath,
            ConfigurationSection target, String newPath) {
        ConfigurationSection section = source.getConfigurationSection(oldPath);
        if (section == null) {
            target.set(newPath, source.get(oldPath));
            return;
        }
        ConfigurationSection destination = target.getConfigurationSection(newPath);
        if (destination == null) {
            destination = target.createSection(newPath);
        }
        for (String key : section.getKeys(false)) {
            copy(section, key, destination, key);
        }
    }

    private static void issue(YamlConfiguration config, ConfigurationSection defaults, String file, String path,
            String message, Object fallback, List<Issue> issues) {
        issues.add(new Issue(file, path, message));
        if (defaults != null && defaults.contains(path)) {
            config.set(path, defaults.get(path));
        } else if (fallback != null) {
            config.set(path, fallback);
        } else {
            config.set(path, null);
        }
    }

    private static int integer(Object value, int fallback) {
        if (!(value instanceof Number)) {
            return fallback;
        }
        double number = ((Number) value).doubleValue();
        return Double.isFinite(number) && number == (int) number ? (int) number : fallback;
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number ? ((Number) value).doubleValue() : fallback;
    }

    private static Map<?, ?> map(Object value) {
        if (value instanceof ConfigurationSection) {
            return ((ConfigurationSection) value).getValues(false);
        }
        return value instanceof Map ? (Map<?, ?>) value : Collections.emptyMap();
    }
}
