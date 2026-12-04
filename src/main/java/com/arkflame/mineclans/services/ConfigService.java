package com.arkflame.mineclans.services;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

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
        route("claims", "claims.enabled", "enabled", "claims.warmup", "warmup",
                "claims.border-particles-enabled", "border-particles-enabled",
                "claims.particle-density", "particle-density",
                "claims.view-distance-chunks", "view-distance-chunks",
                "claims.max-points-per-player", "max-points-per-player",
                "claims.particle-refresh-ticks", "particle-refresh-ticks");
        route("power", "power.enabled", "enabled", "max_power_permissions", "max-power-permissions",
                "power_multipliers", "power-multipliers");
        route("bank", "bank.enabled", "enabled", "menus.personal_bank", "personal-bank-menu",
                "menus.deposit_withdraw", "deposit-withdraw-menu");
        route("events", "events.enabled", "enabled", "events.interval", "interval",
                "events.time-limit", "time-limit", "events.custom-events", "custom-events");
        route("buffs", "buffs.enabled", "enabled", "buffs.custom-buffs", "custom-buffs");
        route("warps");
        route("bluemap");
        route("homes");
        route("description");
        route("claim-flags");
        route("protection");
        route("leaderboard");
        route("invite-expiry");
        route("relations");
        route("roles");
        route("role-editor");
        route("map");
        route("autoclaim");
        route("extras");
        route("motd");
        route("upgrades");
        route("quests");
        route("perks");
        route("levels");
        route("webhook");
        route("holograms");
        route("sounds");
        route("menus");
        route("border-effects");
        route("glow");
        route("chatspy");
        route("seen");
        route("compare");
        route("achievements");
        route("login-streak");
        route("claiminfo");
        route("banklog");
        route("stats");
        route("inactive");
        route("audit");
        route("mute");
        route("rejoin-cooldown");
        route("disband-confirm");
        route("war");
        route("tag");
        route("requests");
        route("welcome");
        route("creation-fee");
        route("playtime");
        route("bank-interest");
        route("language");
        route("stuck");
        route("claim-alerts");
        route("trust");
        route("chat-history");
        route("kill-milestones");
        route("respawn-home");
        route("slow-chat");
        route("rename");
        route("commands");
        route("branding");
    }

    private static void route(String feature, String... paths) {
        Map<String, String> mappings = new LinkedHashMap<>();
        for (int i = 0; i < paths.length; i += 2) {
            mappings.put(paths[i], paths[i + 1]);
        }
        PATHS.put(feature, mappings);
    }

    private final File directory;
    private final Function<String, InputStream> resources;
    private final Logger logger;
    private final Map<String, YamlConfiguration> configs = new LinkedHashMap<>();
    private final Map<String, YamlConfiguration> defaults = new LinkedHashMap<>();
    private final Map<String, String> defaultTexts = new LinkedHashMap<>();
    private final List<ConfigValidator.Issue> issues = new ArrayList<>();
    private final List<String> restartRequired = new ArrayList<>();
    private YamlConfiguration compatibility = new YamlConfiguration();

    public ConfigService(JavaPlugin plugin) throws IOException, InvalidConfigurationException {
        this(plugin.getDataFolder(), plugin::getResource, plugin.getLogger());
    }

    ConfigService(File directory, Function<String, InputStream> resources)
            throws IOException, InvalidConfigurationException {
        this(directory, resources, null);
    }

    ConfigService(File directory, Function<String, InputStream> resources, Logger logger)
            throws IOException, InvalidConfigurationException {
        this.directory = directory;
        this.resources = resources;
        this.logger = logger;
        Files.createDirectories(directory.toPath());
        File legacyFile = new File(directory, "config.yml");
        File backup = new File(directory, "config.yml.bak");
        YamlConfiguration legacy = legacyFile.exists() && !backup.exists() ? loadLegacy(legacyFile) : null;
        if (legacy != null) {
            normalizeLegacyDatabase(legacy);
        }

        for (Map.Entry<String, Map<String, String>> feature : PATHS.entrySet()) {
            String name = feature.getKey();
            String filename = name + ".yml";
            File file = new File(directory, filename);
            ensureFile(filename, file);
            mergeMissingDefaults(filename, file);

            YamlConfiguration config = loadOrQuarantine(filename, file);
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
            validate(name, config, defaults(filename));
            String deprecated = DeprecatedConfigKeys.warning(filename, config);
            if (deprecated != null) {
                warn(deprecated);
            }
            configs.put(name, config);
        }
        if (legacy != null) {
            Files.move(legacyFile.toPath(), backup.toPath());
        }
        rebuildCompatibility();
    }

    private void ensureFile(String filename, File file) throws IOException {
        if (!file.exists()) {
            try (InputStream resource = resources.apply(filename)) {
                if (resource == null) {
                    throw new IOException("Missing bundled configuration: " + filename);
                }
                Files.copy(resource, file.toPath());
            }
        }
    }

    /**
     * Example collections the bundled file ships as content. A server may have removed them on
     * purpose, so the upgrade merge never adds or re-creates their entries.
     */
    private static final Map<String, Set<String>> OPAQUE_PATHS = new LinkedHashMap<>();

    static {
        OPAQUE_PATHS.put("buffs.yml", Collections.singleton("custom-buffs"));
        OPAQUE_PATHS.put("events.yml", Collections.singleton("custom-events"));
    }

    /**
     * Adds keys that the bundled default has but the server file lacks, keeping every
     * existing value and comment. Failures are logged and leave the file untouched.
     */
    private void mergeMissingDefaults(String filename, File file) throws IOException {
        String bundled = defaultText(filename);
        if (bundled == null) {
            return;
        }
        String current = new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        ConfigMerger.Result result = ConfigMerger.merge(current, bundled,
                OPAQUE_PATHS.getOrDefault(filename, Collections.<String>emptySet()));
        if (result.error != null) {
            warn(filename + " was not upgraded with new keys: " + result.error);
            return;
        }
        if (result.changed()) {
            Files.write(file.toPath(), result.text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            info(filename + ": added " + result.added.size() + " new key(s): " + String.join(", ", result.added));
        }
        if (!result.skipped.isEmpty()) {
            warn(filename + " has no block-style parent for new key(s), add them by hand: "
                    + String.join(", ", result.skipped));
        }
    }

    private String defaultText(String filename) {
        String cached = defaultTexts.get(filename);
        if (cached != null) {
            return cached;
        }
        try (InputStream resource = resources.apply(filename)) {
            if (resource == null) {
                return null;
            }
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = resource.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            String text = new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            defaultTexts.put(filename, text);
            return text;
        } catch (IOException exception) {
            warn("Could not read bundled defaults for " + filename + ": " + exception.getMessage());
            return null;
        }
    }

    private void info(String message) {
        if (logger != null) {
            logger.info("MineClans config: " + message);
        }
    }

    private void warn(String message) {
        if (logger != null) {
            logger.warning("MineClans config: " + message);
        }
    }

    /**
     * Reloads every per-feature file from disk and re-validates it. Invalid
     * values are reported through {@link #getIssues()} and replaced with the
     * bundled defaults in memory; loading never throws. Keys that are only read
     * at startup (see {@link #restartRequired()}) keep their running value until
     * the next restart.
     */
    public synchronized List<ConfigValidator.Issue> reload() {
        issues.clear();
        Map<String, Object> before = snapshot(RESTART_REQUIRED);
        for (Map.Entry<String, Map<String, String>> feature : PATHS.entrySet()) {
            String name = feature.getKey();
            String filename = name + ".yml";
            File file = new File(directory, filename);
            YamlConfiguration config;
            try {
                ensureFile(filename, file);
                mergeMissingDefaults(filename, file);
                config = load(file);
            } catch (IOException | InvalidConfigurationException exception) {
                if (logger != null) {
                    logger.log(Level.WARNING, "MineClans could not reload " + filename
                            + "; keeping the previous values", exception);
                }
                continue;
            }
            validate(name, config, defaults(filename));
            configs.put(name, config);
        }
        rebuildCompatibility();
        restartRequired.clear();
        Map<String, Object> after = snapshot(RESTART_REQUIRED);
        for (String key : RESTART_REQUIRED) {
            if (!Objects.equals(before.get(key), after.get(key))) {
                restartRequired.add(key);
            }
        }
        return new ArrayList<>(issues);
    }

    /** Dotted "feature:path" keys whose change only takes effect after a restart. */
    public static final List<String> RESTART_REQUIRED = Collections.unmodifiableList(Arrays.asList(
            "database:type", "database:table-prefix", "database:sqlite.file",
            "database:mysql.host", "database:mysql.port", "database:mysql.database",
            "database:mysql.username", "database:mysql.password", "database:mysql.use-ssl",
            "database:mysql.pool-size", "database:mysql.url",
            "redis:enabled", "redis:host", "redis:port", "redis:ssl", "redis:channel",
            "redis:auth.enabled", "redis:auth.username", "redis:auth.password"));

    /** Restart-only keys whose value changed in the last {@link #reload()}. */
    public synchronized List<String> restartRequired() {
        return new ArrayList<>(restartRequired);
    }

    private Map<String, Object> snapshot(List<String> keys) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String key : keys) {
            int split = key.indexOf(':');
            YamlConfiguration config = configs.get(key.substring(0, split));
            values.put(key, config == null ? null : config.get(key.substring(split + 1)));
        }
        return values;
    }

    /**
     * Startup self-check: one info line per enabled feature. Invalid values were already
     * logged as warnings while loading, so this only adds the summary.
     */
    public void logStartupSummary() {
        if (logger == null) {
            return;
        }
        List<String> enabled = new ArrayList<>();
        for (String feature : PATHS.keySet()) {
            if (configs.containsKey(feature) && isEnabled(feature)) {
                enabled.add(feature);
            }
        }
        for (String feature : enabled) {
            logger.info("MineClans feature enabled: " + feature);
        }
        logger.info("MineClans self-check: " + enabled.size() + " feature(s) enabled, "
                + issues.size() + " config warning(s)" + (issues.isEmpty() ? "" : " (see above)"));
    }

    private void validate(String name, YamlConfiguration config, YamlConfiguration defaults) {
        List<ConfigValidator.Issue> found;
        try {
            found = ConfigValidator.validate(name + ".yml", config, defaults);
        } catch (RuntimeException exception) {
            if (logger != null) {
                logger.log(Level.WARNING, "MineClans could not validate " + name + ".yml; keeping it as-is",
                        exception);
            }
            return;
        }
        for (ConfigValidator.Issue issue : found) {
            issues.add(issue);
            if (logger != null) {
                logger.warning("MineClans config: " + issue);
            }
        }
    }

    private YamlConfiguration defaults(String filename) {
        YamlConfiguration cached = defaults.get(filename);
        if (cached != null) {
            return cached;
        }
        try (InputStream resource = resources.apply(filename)) {
            if (resource == null) {
                return null;
            }
            YamlConfiguration config = new YamlConfiguration();
            config.load(new java.io.InputStreamReader(resource, java.nio.charset.StandardCharsets.UTF_8));
            defaults.put(filename, config);
            return config;
        } catch (IOException | InvalidConfigurationException exception) {
            if (logger != null) {
                logger.log(Level.WARNING, "Could not read bundled defaults for " + filename, exception);
            }
            return null;
        }
    }

    private void rebuildCompatibility() {
        for (String key : compatibility.getKeys(false)) {
            compatibility.set(key, null);
        }
        for (Map.Entry<String, Map<String, String>> feature : PATHS.entrySet()) {
            YamlConfiguration config = configs.get(feature.getKey());
            if (config == null) {
                continue;
            }
            for (Map.Entry<String, String> path : feature.getValue().entrySet()) {
                copy(config, path.getValue(), compatibility, path.getKey());
            }
        }
    }

    private static YamlConfiguration load(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);
        return config;
    }

    /** Legacy config.yml that does not parse is ignored and left in place for the owner to fix. */
    private YamlConfiguration loadLegacy(File legacyFile) throws IOException {
        try {
            return load(legacyFile);
        } catch (InvalidConfigurationException exception) {
            warn("config.yml is not valid YAML, so it was not migrated and is left in place: "
                    + firstLine(exception));
            return null;
        }
    }

    /**
     * Loads a feature file. A file that does not parse is moved aside to "name.yml.broken-&lt;millis&gt;",
     * the bundled defaults are written in its place, and enable continues with those defaults.
     */
    private YamlConfiguration loadOrQuarantine(String filename, File file) throws IOException {
        try {
            return load(file);
        } catch (InvalidConfigurationException exception) {
            File broken = new File(directory, filename + ".broken-" + System.currentTimeMillis());
            Files.move(file.toPath(), broken.toPath());
            String bundled = defaultText(filename);
            Files.write(file.toPath(), (bundled == null ? "" : bundled).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            warn(filename + " is not valid YAML (" + firstLine(exception) + "); the broken file was moved to "
                    + broken.getName() + " and bundled defaults were restored. Check the general server-id if it was "
                    + "in that file.");
            try {
                return load(file);
            } catch (InvalidConfigurationException bundledProblem) {
                throw new IOException("Bundled defaults for " + filename + " are not valid YAML", bundledProblem);
            }
        }
    }

    private static String firstLine(Exception exception) {
        String message = String.valueOf(exception.getMessage());
        int newline = message.indexOf('\n');
        return newline < 0 ? message : message.substring(0, newline);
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

    public boolean getBoolean(String feature, String path, boolean fallback) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? fallback : config.getBoolean(path, fallback);
    }

    public int getInt(String feature, String path, int fallback) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? fallback : config.getInt(path, fallback);
    }

    public long getLong(String feature, String path, long fallback) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? fallback : config.getLong(path, fallback);
    }

    public double getDouble(String feature, String path, double fallback) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? fallback : config.getDouble(path, fallback);
    }

    public List<String> getStringList(String feature, String path) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? new ArrayList<String>() : config.getStringList(path);
    }

    public ConfigurationSection getSection(String feature, String path) {
        YamlConfiguration config = configs.get(feature);
        return config == null ? null : config.getConfigurationSection(path);
    }

    /** Returns the whole feature file as a section, or null when it is not loaded. */
    public ConfigurationSection getRoot(String feature) {
        return configs.get(feature);
    }

    public List<ConfigValidator.Issue> getIssues() {
        return new ArrayList<>(issues);
    }

    public FileConfiguration compatibilityView() {
        return compatibility;
    }
}
