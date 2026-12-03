package com.arkflame.mineclans.services;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public final class LanguageService implements AutoCloseable {
    private static final List<String> CODES = Collections.unmodifiableList(Arrays.asList("en", "es"));
    private static final Method PLAYER_LOCALE = findLocaleMethod(Player.class);
    private static final Method SPIGOT_LOCALE = findLocaleMethod(Player.Spigot.class);

    private final Plugin plugin;
    private volatile ConfigWrapper legacy;
    private boolean enabled;
    private boolean autoDetect;
    private String defaultCode;
    private final File file;
    private ExecutorService writer;
    // Replaced as a whole on reload so async readers never see a half-built or cleared map.
    private volatile Map<String, ConfigWrapper> catalogs = Collections.emptyMap();
    private final Map<UUID, String> preferences = new ConcurrentHashMap<>();
    private final Map<UUID, String> detected = new ConcurrentHashMap<>();
    private boolean saving;
    private boolean dirty;

    public LanguageService(Plugin plugin, ConfigWrapper legacy) {
        this.plugin = plugin;
        this.legacy = legacy;
        ConfigWrapper settings = new ConfigWrapper(plugin, "language.yml").saveDefault().load();
        enabled = settings.getConfig().getBoolean("enabled", true);
        autoDetect = settings.getConfig().getBoolean("auto-detect", true);
        defaultCode = normalize(settings.getString("default-language", "en"));
        file = new File(plugin.getDataFolder(), "player-languages.yml");
        writer = enabled ? Executors.newSingleThreadExecutor() : null;
        if (!enabled) return;
        loadCatalogs();
        loadPreferences();
    }

    /** Re-reads language.yml and both bundled catalogs without losing preferences. */
    public synchronized void reload() {
        ConfigWrapper settings = new ConfigWrapper(plugin, "language.yml").saveDefault().load();
        boolean wasEnabled = enabled;
        enabled = settings.getConfig().getBoolean("enabled", enabled);
        autoDetect = settings.getConfig().getBoolean("auto-detect", autoDetect);
        defaultCode = normalize(settings.getString("default-language", defaultCode));
        if (!enabled) return;
        if (writer == null) {
            writer = Executors.newSingleThreadExecutor();
        }
        loadCatalogs();
        if (!wasEnabled) {
            loadPreferences();
        }
    }

    private void loadCatalogs() {
        Map<String, ConfigurationSection> translations = new HashMap<>();
        for (String code : CODES) {
            String path = "lang/" + code + ".yml";
            new ConfigWrapper(plugin, path).saveDefault();
            try (Reader reader = Files.newBufferedReader(new File(plugin.getDataFolder(), path).toPath(),
                    StandardCharsets.UTF_8)) {
                translations.put(code, YamlConfiguration.loadConfiguration(reader));
            } catch (IOException exception) {
                plugin.getLogger().log(Level.WARNING, "Could not load " + path, exception);
            }
        }
        Map<String, ConfigWrapper> built = new HashMap<>();
        for (String code : CODES) {
            built.put(code, new ConfigWrapper(plugin) {
                @Override
                public String getString(String key, String fallback) {
                    return text(translations, code, defaultCode, key, fallback);
                }

                @Override
                public String getString(String key) {
                    return getString(key, key);
                }

                @Override
                public List<String> getStringList(String key) {
                    List<?> value = lookup(translations, code, defaultCode, key, List.class);
                    if (value == null) return Collections.emptyList();
                    List<String> lines = new ArrayList<>();
                    for (Object line : value) {
                        if (line instanceof String) lines.add((String) line);
                    }
                    return lines;
                }
            });
        }
        catalogs = Collections.unmodifiableMap(built);
    }

    private void loadPreferences() {
        YamlConfiguration stored = YamlConfiguration.loadConfiguration(file);
        for (String id : stored.getKeys(false)) {
            String code = normalize(stored.getString(id, ""));
            if (CODES.contains(code)) {
                try {
                    preferences.put(UUID.fromString(id), code);
                } catch (IllegalArgumentException exception) {
                    plugin.getLogger().warning("Ignoring invalid player UUID in player-languages.yml: " + id);
                }
            }
        }
    }

    static <T> T lookup(Map<String, ConfigurationSection> translations, String playerCode, String defaultCode,
            String key, Class<T> type) {
        for (String code : new String[] {playerCode, defaultCode, "en"}) {
            ConfigurationSection catalog = translations.get(code);
            Object value = catalog == null ? null : catalog.get(key);
            if (type.isInstance(value)) return type.cast(value);
        }
        return null;
    }

    static String text(Map<String, ConfigurationSection> translations, String playerCode, String defaultCode,
            String key, String fallback) {
        String value = lookup(translations, playerCode, defaultCode, key, String.class);
        return value != null ? value : fallback;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Points the fallback catalog at the freshly reloaded messages.yml. */
    public void setLegacy(ConfigWrapper legacy) {
        if (legacy != null) {
            this.legacy = legacy;
        }
    }

    public boolean shouldDetect() {
        return enabled && autoDetect;
    }

    public List<String> codes() {
        return CODES;
    }

    public ConfigWrapper messages(CommandSender recipient) {
        if (recipient instanceof Player) {
            return messages(((Player) recipient).getUniqueId());
        }
        return catalogFor(defaultCode);
    }

    /**
     * Catalog for a player identified only by UUID, such as an offline member. Stored
     * preferences apply even when the player is not online; unknown players get the
     * default language. Never throws: a missing catalog falls back to the legacy file.
     */
    public ConfigWrapper messages(UUID playerId) {
        if (playerId == null) {
            return catalogFor(defaultCode);
        }
        String code = preferences.getOrDefault(playerId, detected.getOrDefault(playerId, defaultCode));
        return catalogFor(code);
    }

    /** Language code a player (identified by UUID) is shown: stored preference, then detection, then the default. */
    public String codeFor(UUID playerId) {
        if (playerId == null) {
            return defaultCode;
        }
        return preferences.getOrDefault(playerId, detected.getOrDefault(playerId, defaultCode));
    }

    /** Language code used when a player has none, from language.yml. */
    public String defaultCode() {
        return defaultCode;
    }

    private ConfigWrapper catalogFor(String code) {
        Map<String, ConfigWrapper> current = catalogs;
        if (!enabled || current.isEmpty()) return legacy;
        ConfigWrapper catalog = current.get(code);
        if (catalog == null) catalog = current.get(defaultCode);
        if (catalog == null) catalog = current.get("en");
        return catalog != null ? catalog : legacy;
    }

    public void detect(Player player) {
        if (!shouldDetect() || preferences.containsKey(player.getUniqueId())) return;
        try {
            String locale = PLAYER_LOCALE != null ? (String) PLAYER_LOCALE.invoke(player)
                    : SPIGOT_LOCALE != null ? (String) SPIGOT_LOCALE.invoke(player.spigot()) : null;
            String code = locale == null ? "" : normalize(locale);
            if (CODES.contains(code)) detected.put(player.getUniqueId(), code);
            else detected.remove(player.getUniqueId());
        } catch (ReflectiveOperationException exception) {
            plugin.getLogger().log(Level.FINE, "Could not read player locale", exception);
        }
    }

    public void forget(Player player) {
        detected.remove(player.getUniqueId());
    }

    public synchronized boolean setLanguage(Player player, String language) {
        String code = language.toLowerCase(Locale.ROOT);
        if (!enabled || writer == null || writer.isShutdown() || !CODES.contains(code)) return false;
        preferences.put(player.getUniqueId(), code);
        dirty = true;
        if (!saving) {
            saving = true;
            writer.execute(this::save);
        }
        return true;
    }

    private void save() {
        while (true) {
            Map<UUID, String> snapshot;
            synchronized (this) {
                if (!dirty) {
                    saving = false;
                    return;
                }
                dirty = false;
                snapshot = new HashMap<>(preferences);
            }
            try {
                YamlConfiguration yaml = new YamlConfiguration();
                snapshot.forEach((id, code) -> yaml.set(id.toString(), code));
                File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
                yaml.save(temporary);
                try {
                    Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException exception) {
                    Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException exception) {
                plugin.getLogger().log(Level.WARNING, "Could not save player languages", exception);
                synchronized (this) {
                    dirty = true;
                    saving = false;
                }
                return;
            }
        }
    }

    @Override
    public void close() {
        if (!enabled || writer == null) return;
        synchronized (this) {
            if (writer.isShutdown()) return;
            writer.execute(this::save);
            writer.shutdown();
        }
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Player language writes did not finish before shutdown");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static String normalize(String locale) {
        return locale.toLowerCase(Locale.ROOT).split("[-_]", 2)[0];
    }

    private static Method findLocaleMethod(Class<?> type) {
        try {
            return type.getMethod("getLocale");
        } catch (NoSuchMethodException exception) {
            return null;
        }
    }
}
