package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public class LanguageServiceTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void fallsBackFromPlayerToDefaultThenEnglishThenKey() {
        Map<String, ConfigurationSection> translations = new HashMap<>();
        YamlConfiguration player = new YamlConfiguration();
        YamlConfiguration defaults = new YamlConfiguration();
        YamlConfiguration english = new YamlConfiguration();
        player.set("first", "player value");
        defaults.set("first", "default value");
        defaults.set("second", "");
        english.set("second", "english value");
        english.set("third", "english value");
        translations.put("es", player);
        translations.put("other", defaults);
        translations.put("en", english);

        assertEquals("player value", LanguageService.text(translations, "es", "other", "first", "first"));
        assertEquals("default value", LanguageService.text(translations, "xx", "other", "first", "first"));
        assertEquals("", LanguageService.text(translations, "es", "other", "second", "second"));
        assertEquals("english value", LanguageService.text(translations, "es", "other", "third", "third"));
        assertEquals("missing", LanguageService.text(translations, "es", "other", "missing", "missing"));
    }

    @Test
    public void offlineRecipientsUseStoredLanguageAndFallBackWithoutThrowing() throws Exception {
        Plugin plugin = testPlugin(folder.newFolder());
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    if ("getUniqueId".equals(method.getName())) return new UUID(0, 1);
                    throw new UnsupportedOperationException(method.getName());
                });
        ConfigWrapper legacy = new ConfigWrapper(plugin, load("messages.yml"));
        try (LanguageService service = new LanguageService(plugin, legacy)) {
            assertTrue(service.setLanguage(player, "es"));
            // Offline member: only the UUID is known, no Player object exists.
            assertEquals("Sin ganador", service.messages(new UUID(0, 1)).getString("event.end.default_winner"));
            assertEquals("No Winner", service.messages(new UUID(9, 9)).getString("event.end.default_winner"));
            assertEquals("No Winner", service.messages((UUID) null).getString("event.end.default_winner"));
            assertEquals("No Winner", service.messages((CommandSender) null).getString("event.end.default_winner"));
        }
    }

    @Test
    public void bundledCatalogsCoverEveryLegacyKey() throws Exception {
        YamlConfiguration legacy = load("messages.yml");
        YamlConfiguration en = load("lang/en.yml");
        YamlConfiguration es = load("lang/es.yml");
        assertEquals(legacy.getKeys(true), en.getKeys(true));
        assertEquals(legacy.getKeys(true), es.getKeys(true));
        assertEquals("&aIdioma cambiado a %code%.", es.getString("factions.lang.changed"));
    }

    @Test
    public void detectsLocaleAndPersistsExplicitPreferenceAcrossRestarts() throws Exception {
        Plugin plugin = testPlugin(folder.newFolder());
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId": return new UUID(0, 1);
                        case "getLocale": return "es_mx";
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
        ConfigWrapper legacy = new ConfigWrapper(plugin, load("messages.yml"));
        try (LanguageService service = new LanguageService(plugin, legacy)) {
            service.detect(player);
            assertEquals("Sin ganador", service.messages(player).getString("event.end.default_winner"));
            assertTrue(service.setLanguage(player, "en"));
        }
        try (LanguageService service = new LanguageService(plugin, legacy)) {
            service.detect(player);
            assertEquals("No Winner", service.messages(player).getString("event.end.default_winner"));
        }
    }

    @Test
    public void disabledServiceReturnsLegacyMessages() throws Exception {
        File data = folder.newFolder();
        Files.write(new File(data, "language.yml").toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));
        Plugin plugin = testPlugin(data);
        ConfigWrapper legacy = new ConfigWrapper(plugin, load("messages.yml"));
        try (LanguageService service = new LanguageService(plugin, legacy)) {
            assertSame(legacy, service.messages((org.bukkit.command.CommandSender) null));
        }
    }

    private static Plugin testPlugin(File data) {
        return (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[] {Plugin.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getDataFolder": return data;
                        case "getResource": return LanguageServiceTest.class.getClassLoader()
                                .getResourceAsStream((String) args[0]);
                        case "getLogger": return Logger.getLogger(LanguageServiceTest.class.getName());
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private static YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                LanguageServiceTest.class.getClassLoader().getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
