package com.arkflame.mineclans.services;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigService {
    private static final Map<String, Map<String, String>> PATHS = new LinkedHashMap<>();

    static {
        // Feature file, followed by pairs of legacy and feature-local paths.
        route("general", "serverId", "server-id", "bungee", "cross-server-homes",
                "home.warmup", "home-warmup-seconds", "weights", "score-weights");
        route("database", "database.type", "type", "database.table-prefix", "table-prefix",
                "database.sqlite", "sqlite", "database.mysql", "mysql");
        route("redis", "redis.enabled", "enabled", "redis.host", "host", "redis.port", "port",
                "redis.ssl", "ssl", "redis.channel", "channel", "redis.auth", "auth");
        route("chat", "chat.enabled", "enabled");
        route("chest", "chest.enabled", "enabled");
        route("claims", "claims.enabled", "enabled", "claims.warmup", "warmup");
        route("power", "power.enabled", "enabled", "max_power_permissions", "max-power-permissions",
                "power_multipliers", "power-multipliers");
        route("bank", "bank.enabled", "enabled", "menus.personal_bank", "personal-bank-menu",
                "menus.deposit_withdraw", "deposit-withdraw-menu");
        route("events", "events.enabled", "enabled", "events.interval", "interval",
                "events.time-limit", "time-limit", "events.custom-events", "custom-events");
        route("buffs", "buffs.enabled", "enabled", "buffs.custom-buffs", "custom-buffs");
        route("warps");
        route("description");
        route("claim-flags");
        route("leaderboard");
        route("invite-expiry");
        route("relations");
        route("roles");
        route("map");
        route("autoclaim");
        route("extras");
    }

    private static void route(String feature, String... paths) {
        Map<String, String> mappings = new LinkedHashMap<>();
        for (int i = 0; i < paths.length; i += 2) {
            mappings.put(paths[i], paths[i + 1]);
        }
        PATHS.put(feature, mappings);
    }

    private final Map<String, YamlConfiguration> configs = new LinkedHashMap<>();
    private final YamlConfiguration compatibility = new YamlConfiguration();

    public ConfigService(JavaPlugin plugin) throws IOException, InvalidConfigurationException {
        this(plugin.getDataFolder(), plugin::getResource);
    }

    ConfigService(File directory, Function<String, InputStream> resources)
            throws IOException, InvalidConfigurationException {
        Files.createDirectories(directory.toPath());
        File legacyFile = new File(directory, "config.yml");
        File backup = new File(directory, "config.yml.bak");
        YamlConfiguration legacy = legacyFile.exists() && !backup.exists() ? load(legacyFile) : null;
        if (legacy != null) {
            normalizeLegacyDatabase(legacy);
        }

        for (Map.Entry<String, Map<String, String>> feature : PATHS.entrySet()) {
            String name = feature.getKey();
            String filename = name + ".yml";
            File file = new File(directory, filename);
            if (!file.exists()) {
                try (InputStream defaults = resources.apply(filename)) {
                    if (defaults == null) {
                        throw new IOException("Missing bundled configuration: " + filename);
                    }
                    Files.copy(defaults, file.toPath());
                }
            }

            YamlConfiguration config = load(file);
            boolean changed = false;
            if (legacy != null) {
                for (Map.Entry<String, String> path : feature.getValue().entrySet()) {
                    if (legacy.contains(path.getKey())) {
                        if (path.getValue().equals("custom-events") || path.getValue().equals("custom-buffs")) {
                            config.set(path.getValue(), null);
                        }
                        copy(legacy, path.getKey(), config, path.getValue());
                        changed = true;
                    }
                }
            }
            if ("general".equals(name) && config.getString("server-id", "").trim().isEmpty()) {
                config.set("server-id", UUID.randomUUID().toString());
                changed = true;
            }
            if (changed) {
                config.save(file);
            }
            configs.put(name, config);
            for (Map.Entry<String, String> path : feature.getValue().entrySet()) {
                copy(config, path.getValue(), compatibility, path.getKey());
            }
        }
        if (legacy != null) {
            Files.move(legacyFile.toPath(), backup.toPath());
        }
    }

    private static YamlConfiguration load(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);
        return config;
    }

    private static void normalizeLegacyDatabase(YamlConfiguration legacy) {
        if (!legacy.contains("database.type") && legacy.contains("mysql.enabled")) {
            legacy.set("database.type", legacy.getBoolean("mysql.enabled") ? "MYSQL" : "SQLITE");
        }
        String[] keys = {"table-prefix", "url", "username", "password"};
        for (String key : keys) {
            String target = ("table-prefix".equals(key) ? "database." : "database.mysql.") + key;
            boolean useLegacy = !legacy.contains(target)
                    || ("url".equals(key) && legacy.getString(target, "").trim().isEmpty());
            if (useLegacy && legacy.contains("mysql." + key)) {
                legacy.set(target, legacy.get("mysql." + key));
            }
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

    public Object get(String feature, String path) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? null : config.get(path);
    }

    public boolean isEnabled(String feature) {
        YamlConfiguration config = configs.get(feature);
        return config != null && config.getBoolean("enabled", true);
    }

    public FileConfiguration compatibilityView() {
        return compatibility;
    }
}
