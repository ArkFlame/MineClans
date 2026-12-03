package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class EconomyFeatureConfigTest {
    private YamlConfiguration load(String file) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/" + file), StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            return config;
        }
    }

    @Test
    public void bundledQuestFileDefinesDailyAndWeeklyQuests() throws Exception {
        YamlConfiguration config = load("quests.yml");
        assertTrue(config.getBoolean("enabled"));
        ConfigurationSection daily = config.getConfigurationSection("daily");
        ConfigurationSection weekly = config.getConfigurationSection("weekly");
        assertNotNull(daily);
        assertNotNull(weekly);
        assertFalse(daily.getKeys(false).isEmpty());
        assertFalse(weekly.getKeys(false).isEmpty());
        for (String id : daily.getKeys(false)) {
            String type = daily.getString(id + ".type");
            assertTrue(type, "block-mine".equals(type) || "player-kill".equals(type)
                    || "deposit-money".equals(type));
            assertTrue(daily.getInt(id + ".target") > 0);
        }
    }

    @Test
    public void bundledPerkFileHasParsableEffectsAndPrices() throws Exception {
        YamlConfiguration config = load("perks.yml");
        assertTrue(config.getBoolean("enabled"));
        ConfigurationSection perks = config.getConfigurationSection("perks");
        assertNotNull(perks);
        assertFalse(perks.getKeys(false).isEmpty());
        for (String key : perks.getKeys(false)) {
            assertNotNull(config.getString("perks." + key + ".material"));
            assertTrue(config.getDouble("perks." + key + ".price") >= 0);
            List<String> effects = config.getStringList("perks." + key + ".effects");
            assertFalse(key, effects.isEmpty());
            for (String effect : effects) {
                assertTrue(effect, effect.split(",").length >= 2);
            }
        }
    }

    @Test
    public void bundledLevelFileHasStrictlyIncreasingThresholds() throws Exception {
        YamlConfiguration config = load("levels.yml");
        assertTrue(config.getBoolean("enabled"));
        ConfigurationSection levels = config.getConfigurationSection("levels");
        assertNotNull(levels);
        long previous = 0;
        for (String key : levels.getKeys(false)) {
            long required = levels.getLong(key + ".required-xp");
            assertTrue(key, required > previous);
            previous = required;
        }
    }

    @Test
    public void webhookIsDisabledByDefault() throws Exception {
        YamlConfiguration config = load("webhook.yml");
        assertFalse(config.getBoolean("enabled", true));
        assertTrue(config.getLong("rate-limit-seconds", 2) >= 0);
        assertTrue(config.getInt("queue-limit", 64) > 0);
    }

    @Test
    public void bundledFeatureFilesValidateWithoutIssues() throws Exception {
        for (String file : new String[] {"quests.yml", "perks.yml", "levels.yml", "webhook.yml"}) {
            YamlConfiguration config = load(file);
            assertTrue(file, ConfigValidator.validate(file, config, config).isEmpty());
        }
    }

    @Test
    public void questPeriodKeysAreStableAndDistinct() {
        Map<String, String> daily = new java.util.HashMap<>();
        daily.put(QuestService.Period.DAILY.name(), QuestService.Period.DAILY.key());
        daily.put(QuestService.Period.WEEKLY.name(), QuestService.Period.WEEKLY.key());
        assertNotNull(daily.get("DAILY"));
        assertNotNull(daily.get("WEEKLY"));
        assertFalse(daily.get("DAILY").equals(daily.get("WEEKLY")));
    }
}
