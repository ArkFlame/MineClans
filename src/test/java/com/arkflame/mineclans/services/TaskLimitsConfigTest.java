package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/** tasks.yml keys for the per-period caps and the event minimum, parsed the way reload() reads them. */
public class TaskLimitsConfigTest {

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(text);
        return config;
    }

    @Test
    public void missingKeysKeepTheDocumentedDefaults() throws Exception {
        TaskRules.Limits limits = TaskService.parseLimits(yaml("enabled: true\n"));
        assertEquals(0, limits.dailyCap);
        assertEquals(0, limits.weeklyCap);
        assertEquals(1, limits.eventMinScore);
    }

    @Test
    public void capsAndMinimumAreReadFromTheirKeys() throws Exception {
        TaskRules.Limits limits = TaskService.parseLimits(yaml(
                "daily-cap: 3\nweekly-cap: 10\nevents:\n  min-score: 5\n"));
        assertEquals(3, limits.dailyCap);
        assertEquals(10, limits.weeklyCap);
        assertEquals(5, limits.eventMinScore);
    }

    @Test
    public void negativeValuesClampToZero() throws Exception {
        TaskRules.Limits limits = TaskService.parseLimits(yaml(
                "daily-cap: -4\nweekly-cap: -1\nevents:\n  min-score: -2\n"));
        assertEquals(0, limits.dailyCap);
        assertEquals(0, limits.weeklyCap);
        assertEquals(0, limits.eventMinScore);
    }
}
