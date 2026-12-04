package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ConfigValidatorTest {
    @Rule
    public final TemporaryFolder directory = new TemporaryFolder();

    @Test
    public void rejectsNegativeCostsAndZeroChestPagesThenFallsBackToDefaults() throws Exception {
        YamlConfiguration config = defaults("upgrades.yml");
        java.util.List<java.util.Map<String, Object>> levels = new java.util.ArrayList<>();
        java.util.Map<String, Object> level = new java.util.LinkedHashMap<>();
        java.util.Map<String, Object> requirements = new java.util.LinkedHashMap<>();
        requirements.put("money", -5);
        requirements.put("min_members", 2);
        requirements.put("min_kills", 10);
        level.put("value", 5);
        level.put("requirements", requirements);
        levels.add(level);
        config.set("upgrades.member_cap.levels", levels);
        java.util.List<java.util.Map<String, Object>> pages = new java.util.ArrayList<>();
        java.util.Map<String, Object> page = new java.util.LinkedHashMap<>();
        page.put("value", 0);
        page.put("requirements", new java.util.LinkedHashMap<String, Object>());
        pages.add(page);
        config.set("upgrades.chest_pages.levels", pages);

        List<ConfigValidator.Issue> issues = ConfigValidator.validate("upgrades.yml", config, defaults("upgrades.yml"));

        assertTrue(issue(issues, "upgrades.member_cap.levels.0.requirements.money"));
        assertTrue(issue(issues, "upgrades.chest_pages.levels.0.value"));
        assertEquals(1000, ((Number) ((java.util.Map<?, ?>) ((java.util.Map<?, ?>) config
                .getMapList("upgrades.member_cap.levels").get(0)).get("requirements")).get("money")).intValue());
        assertEquals(2, ((Number) ((java.util.Map<?, ?>) config
                .getMapList("upgrades.chest_pages.levels").get(0)).get("value")).intValue());
    }

    @Test
    public void reportsMissingUpgradeLevelsAndRestoresTheBundledSection() throws Exception {
        YamlConfiguration config = defaults("upgrades.yml");
        config.set("upgrades.power_cap.levels", null);

        List<ConfigValidator.Issue> issues = ConfigValidator.validate("upgrades.yml", config, defaults("upgrades.yml"));

        assertTrue(issue(issues, "upgrades.power_cap.levels"));
        assertEquals(2, config.getMapList("upgrades.power_cap.levels").size());
    }

    @Test
    public void reportsWronglyTypedRequirementValuesWithoutThrowing() throws Exception {
        YamlConfiguration config = defaults("upgrades.yml");
        java.util.List<java.util.Map<String, Object>> levels = new java.util.ArrayList<>();
        java.util.Map<String, Object> level = new java.util.LinkedHashMap<>();
        java.util.Map<String, Object> requirements = new java.util.LinkedHashMap<>();
        requirements.put("money", "free");
        requirements.put("min_members", "two");
        level.put("value", 5);
        level.put("requirements", requirements);
        levels.add(level);
        config.set("upgrades.member_cap.levels", levels);

        List<ConfigValidator.Issue> issues = ConfigValidator.validate("upgrades.yml", config, defaults("upgrades.yml"));

        assertTrue(issue(issues, "upgrades.member_cap.levels.0.requirements.money"));
        assertEquals(2, config.getMapList("upgrades.member_cap.levels").size());
    }

    @Test
    public void toleratesMalformedSectionsWithoutThrowing() throws Exception {
        YamlConfiguration config = defaults("upgrades.yml");
        config.set("upgrades.member_cap.levels", "not a list");
        config.set("upgrades.power_cap", "not a mapping");

        assertFalse(ConfigValidator.validate("upgrades.yml", config, defaults("upgrades.yml")).isEmpty());

        YamlConfiguration sounds = defaults("sounds.yml");
        sounds.set("sounds", 7);
        ConfigValidator.validate("sounds.yml", sounds, defaults("sounds.yml"));

        YamlConfiguration buffs = defaults("buffs.yml");
        buffs.set("custom-buffs", "not a mapping");
        ConfigValidator.validate("buffs.yml", buffs, defaults("buffs.yml"));
    }

    @Test
    public void reportsUnknownMaterialsAndSoundsWithFileAndKey() throws Exception {
        YamlConfiguration buffs = defaults("buffs.yml");
        buffs.set("custom-buffs.speed.material", "NOT_A_MATERIAL");
        List<ConfigValidator.Issue> buffIssues = ConfigValidator.validate("buffs.yml", buffs, defaults("buffs.yml"));
        ConfigValidator.Issue material = find(buffIssues, "custom-buffs.speed.material");
        assertTrue(material != null && material.file.equals("buffs.yml"));
        assertEquals("SUGAR", buffs.getString("custom-buffs.speed.material"));

        YamlConfiguration sounds = defaults("sounds.yml");
        sounds.set("sounds.info.sound", "definitely_not_a_sound");
        List<ConfigValidator.Issue> soundIssues = ConfigValidator.validate("sounds.yml", sounds, defaults("sounds.yml"));
        assertTrue(issue(soundIssues, "sounds.info.sound"));
        assertEquals("BLOCK_NOTE_BLOCK_PLING", sounds.getString("sounds.info.sound"));
    }

    @Test
    public void rejectsInvalidTypesAndRangesWithoutThrowing() throws Exception {
        YamlConfiguration general = defaults("general.yml");
        general.set("enabled", "yes");
        general.set("home-warmup-seconds", -1);
        general.set("score-weights.kill", "a lot");

        List<ConfigValidator.Issue> issues = ConfigValidator.validate("general.yml", general, defaults("general.yml"));

        assertTrue(issue(issues, "enabled"));
        assertTrue(issue(issues, "home-warmup-seconds"));
        assertTrue(issue(issues, "score-weights.kill"));
        assertTrue(general.getBoolean("enabled"));
        assertEquals(10, general.getInt("home-warmup-seconds"));
    }

    @Test
    public void featureKeysAreSelectedByCaseInsensitiveFileNameAndNullConfigIsEmpty() throws Exception {
        YamlConfiguration claims = defaults("claims.yml");
        claims.set("particle-refresh-ticks", -4);
        List<ConfigValidator.Issue> issues = ConfigValidator.validate("Claims.YML", claims, defaults("claims.yml"));
        assertTrue(issue(issues, "particle-refresh-ticks"));

        YamlConfiguration unknown = defaults("general.yml");
        unknown.set("particle-refresh-ticks", -4);
        assertFalse(issue(ConfigValidator.validate("unknown-feature.yml", unknown, defaults("general.yml")),
                "particle-refresh-ticks"));

        assertTrue(ConfigValidator.validate("claims.yml", null, defaults("claims.yml")).isEmpty());
    }

    @Test
    public void acceptsValidValuesWithoutReportingAnything() throws Exception {
        for (String file : new String[] {"general.yml", "database.yml", "redis.yml", "claims.yml", "power.yml",
                "events.yml", "buffs.yml", "upgrades.yml", "holograms.yml", "sounds.yml", "invite-expiry.yml"}) {
            assertTrue(file, ConfigValidator.validate(file, defaults(file), defaults(file)).isEmpty());
        }
    }

    @Test
    public void serviceFallsBackToDefaultsWhenLoadingABrokenFile() throws Exception {
        File folder = directory.getRoot();
        Files.write(new File(folder, "upgrades.yml").toPath(),
                ("enabled: true\nbase_member_cap: -2\nupgrades:\n  member_cap:\n    levels: []\n"
                        + "  power_cap:\n    levels: []\n  chest_pages:\n    levels: []\n")
                        .getBytes(StandardCharsets.UTF_8));

        ConfigService service = new ConfigService(folder, this::resource);

        assertTrue(service.getInt("upgrades", "base_member_cap", 5) > 0);
        assertFalse(service.getIssues().isEmpty());
    }

    @Test
    public void disabledFeatureTogglesAreIndependentPerFile() throws Exception {
        File folder = directory.getRoot();
        Files.write(new File(folder, "warps.yml").toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(folder, "holograms.yml").toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(folder, "upgrades.yml").toPath(),
                "enabled: false\nbase_member_cap: 5\n".getBytes(StandardCharsets.UTF_8));

        ConfigService service = new ConfigService(folder, this::resource);

        assertFalse(service.isEnabled("warps"));
        assertFalse(service.isEnabled("holograms"));
        assertFalse(service.isEnabled("upgrades"));
        assertTrue(service.isEnabled("chat"));
    }

    @Test
    public void featureCommandsAreGatedByConfigService() throws Exception {
        File folder = directory.getRoot();
        Files.write(new File(folder, "warps.yml").toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(folder, "upgrades.yml").toPath(),
                "enabled: false\nbase_member_cap: 5\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(folder, "holograms.yml").toPath(), "enabled: false\n".getBytes(StandardCharsets.UTF_8));

        ConfigService service = new ConfigService(folder, this::resource);

        assertFalse(com.arkflame.mineclans.features.FeatureCommand.enabled(service, "warps"));
        assertFalse(com.arkflame.mineclans.features.FeatureCommand.enabled(service, "upgrades"));
        assertFalse(com.arkflame.mineclans.features.FeatureCommand.enabled(service, "holograms"));
        assertTrue(com.arkflame.mineclans.features.FeatureCommand.enabled(service, "chat"));
    }

    /** Every relation switch ships off, so an unedited protection.yml changes nothing in claims. */
    @Test
    public void bundledProtectionSwitchesAllDefaultToOff() throws Exception {
        YamlConfiguration bundled = defaults("protection.yml");
        for (String relation : new String[] {"ally", "truce"}) {
            for (String capability : new String[] {"build", "break", "interact", "container-access"}) {
                assertFalse(relation + "." + capability, bundled.getBoolean(relation + "." + capability, true));
            }
        }
        assertTrue(bundled.getBoolean("enabled", false));
    }

    /** A non-boolean grant is replaced with the bundled default (off), never read as a grant. */
    @Test
    public void protectionSwitchesMustBeBooleans() throws Exception {
        YamlConfiguration config = defaults("protection.yml");
        config.set("ally.build", "yes please");
        config.set("truce.container-access", 1);
        List<ConfigValidator.Issue> issues = ConfigValidator.validate("protection.yml", config,
                defaults("protection.yml"));
        assertTrue(issue(issues, "ally.build"));
        assertTrue(issue(issues, "truce.container-access"));
        assertEquals(Boolean.FALSE, config.get("ally.build"));
        assertEquals(Boolean.FALSE, config.get("truce.container-access"));
    }

    private static boolean issue(List<ConfigValidator.Issue> issues, String key) {
        return find(issues, key) != null;
    }

    private static ConfigValidator.Issue find(List<ConfigValidator.Issue> issues, String key) {
        for (ConfigValidator.Issue issue : issues) {
            if (issue.key.equals(key)) {
                return issue;
            }
        }
        return null;
    }

    private static YamlConfiguration defaults(String name) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        try (InputStream stream = ConfigValidatorTest.class.getResourceAsStream("/" + name)) {
            config.load(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return config;
    }

    private InputStream resource(String name) {
        return getClass().getResourceAsStream("/" + name);
    }
}
