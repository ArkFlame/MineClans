package com.arkflame.mineclans.services;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ConfigServiceTest {
    @Rule
    public TemporaryFolder directory = new TemporaryFolder();

    @Test
    public void migratesLegacyValuesOnceAndRetainsOriginalBackup() throws Exception {
        File folder = directory.getRoot();
        File legacy = new File(folder, "config.yml");
        byte[] original = ("# Keep this comment in the backup\n"
                + "serverId: server-one\nbungee: false\nhome: {warmup: 19}\n"
                + "max_power_permissions: [11, 22]\nweights: {kill: 2.5}\n"
                + "claims: {enabled: false, warmup: 23}\n"
                + "redis: {enabled: false, auth: {username: my-user}}\n"
                + "mysql: {enabled: true, table-prefix: custom, username: sql-user}\n"
                + "menus: {personal_bank: {title: Treasury}}\n"
                + "events: {enabled: false, custom-events: {test: {objectives: {block_mine: 3}}}}\n"
                + "buffs: {custom-buffs: {test: {effects: ['SPEED,0,30']}}}\n")
                .getBytes(StandardCharsets.UTF_8);
        Files.write(legacy.toPath(), original);
        File claimsFile = new File(folder, "claims.yml");
        Files.write(claimsFile.toPath(), "enabled: true\nwarmup: 10\n".getBytes(StandardCharsets.UTF_8));

        ConfigService service = load();
        assertFalse(legacy.exists());
        assertArrayEquals(original, Files.readAllBytes(new File(folder, "config.yml.bak").toPath()));
        assertEquals("server-one", service.get("general", "server-id"));
        assertFalse(service.compatibilityView().getBoolean("bungee"));
        assertEquals(19, service.compatibilityView().getInt("home.warmup"));
        assertEquals(Arrays.asList(11, 22), service.compatibilityView().getIntegerList("max_power_permissions"));
        assertEquals(2.5, service.compatibilityView().getDouble("weights.kill"), 0);
        assertEquals(0.01, service.compatibilityView().getDouble("weights.money"), 0);
        assertFalse(service.isEnabled("claims"));
        assertEquals(23, service.get("claims", "warmup"));
        assertFalse(service.compatibilityView().getBoolean("redis.enabled"));
        assertEquals("my-user", service.get("redis", "auth.username"));
        assertEquals("MYSQL", service.get("database", "type"));
        assertEquals("custom", service.get("database", "table-prefix"));
        assertEquals("sql-user", service.get("database", "mysql.username"));
        assertEquals(10, service.get("database", "mysql.pool-size"));
        assertEquals("Treasury", service.compatibilityView().getString("menus.personal_bank.title"));
        assertEquals(3, service.compatibilityView().getInt("events.custom-events.test.objectives.block_mine"));
        assertEquals(Collections.singleton("test"),
                service.compatibilityView().getConfigurationSection("events.custom-events").getKeys(false));
        assertEquals(Collections.singletonList("SPEED,0,30"),
                service.compatibilityView().getStringList("buffs.custom-buffs.test.effects"));

        YamlConfiguration claims = YamlConfiguration.loadConfiguration(claimsFile);
        claims.set("warmup", 31);
        claims.save(claimsFile);
        Files.write(legacy.toPath(), original);
        assertEquals(31, load().compatibilityView().getInt("claims.warmup"));
        assertArrayEquals(original, Files.readAllBytes(new File(folder, "config.yml.bak").toPath()));
    }

    @Test
    public void preservesDatabasePrecedenceAndBlankUrlFallback() throws Exception {
        File legacy = new File(directory.getRoot(), "config.yml");
        Files.write(legacy.toPath(), ("database: {type: MYSQL, mysql: {url: '', username: current}}\n"
                + "mysql: {enabled: false, url: 'jdbc:mysql://host/legacy', username: old}\n")
                .getBytes(StandardCharsets.UTF_8));

        ConfigService service = load();
        assertEquals("MYSQL", service.compatibilityView().getString("database.type"));
        assertEquals("current", service.compatibilityView().getString("database.mysql.username"));
        assertEquals("jdbc:mysql://host/legacy", service.compatibilityView().getString("database.mysql.url"));
    }

    @Test
    public void installsFeatureDefaultsAndPersistsGeneratedIdentity() throws Exception {
        ConfigService service = load();
        assertNotNull(UUID.fromString(service.compatibilityView().getString("serverId")));
        assertEquals(service.get("general", "server-id"), load().get("general", "server-id"));
        assertTrue(service.isEnabled("chat"));
        assertTrue(service.isEnabled("chest"));
        assertTrue(service.isEnabled("bank"));
        assertEquals("SQLITE", service.compatibilityView().getString("database.type"));
        assertEquals(25, service.compatibilityView().getInt("events.interval"));
        assertEquals("SUGAR", service.get("buffs", "custom-buffs.speed.material"));
        assertFalse(new File(directory.getRoot(), "config.yml").exists());
        assertFalse(new File(directory.getRoot(), "config.yml.bak").exists());
    }

    @Test
    public void leavesLegacyFileInPlaceWhenMigrationCannotLoadAFeature() throws Exception {
        File legacy = new File(directory.getRoot(), "config.yml");
        Files.write(legacy.toPath(), "bungee: false\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(directory.getRoot(), "claims.yml").toPath(),
                "warmup: [\n".getBytes(StandardCharsets.UTF_8));

        org.junit.Assert.assertThrows(InvalidConfigurationException.class, this::load);
        assertTrue(legacy.isFile());
        assertFalse(new File(directory.getRoot(), "config.yml.bak").exists());
    }

    private ConfigService load() throws Exception {
        return new ConfigService(directory.getRoot(), name -> getClass().getResourceAsStream("/" + name));
    }

    @Test
    public void reloadIsIdempotentAndReReadsEveryFeatureFile() throws Exception {
        ConfigService service = load();
        String serverId = (String) service.get("general", "server-id");
        assertTrue(service.isEnabled("warps"));

        assertTrue(service.reload().isEmpty());
        assertEquals(serverId, service.get("general", "server-id"));
        assertTrue(service.isEnabled("warps"));
        assertEquals(100, service.getInt("holograms", "duration-ticks", -1));

        File warps = new File(directory.getRoot(), "warps.yml");
        Files.write(warps.toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));
        File holograms = new File(directory.getRoot(), "holograms.yml");
        Files.write(holograms.toPath(), "enabled: true\nduration-ticks: 40\ndistance: 1.5\n"
                .getBytes(StandardCharsets.UTF_8));

        assertEquals(0, service.reload().size());
        assertFalse(service.isEnabled("warps"));
        assertEquals(40, service.getInt("holograms", "duration-ticks", -1));
        assertEquals(1.5, service.getDouble("holograms", "distance", -1), 0);

        for (int i = 0; i < 3; i++) {
            assertTrue(service.reload().isEmpty());
            assertFalse(service.isEnabled("warps"));
            assertEquals(40, service.getInt("holograms", "duration-ticks", -1));
        }
    }

    @Test
    public void reloadFallsBackToDefaultsAndReportsInvalidValues() throws Exception {
        ConfigService service = load();
        File upgrades = new File(directory.getRoot(), "upgrades.yml");
        Files.write(upgrades.toPath(), "enabled: true\nbase_member_cap: -3\n".getBytes(StandardCharsets.UTF_8));

        assertFalse(service.reload().isEmpty());
        assertEquals(5, service.getInt("upgrades", "base_member_cap", 5));
        assertTrue(service.isEnabled("upgrades"));
    }
}
