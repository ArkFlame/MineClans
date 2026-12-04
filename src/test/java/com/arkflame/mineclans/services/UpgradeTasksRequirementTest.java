package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;

/** The `tasks:` upgrade requirement: parsed from upgrades.yml, checked against the clan's TASKS total. */
public class UpgradeTasksRequirementTest {

    @Test
    public void tasksKeyIsParsedAsTheMinimumTaskCount() {
        Map<String, Object> level = new java.util.LinkedHashMap<>();
        level.put("value", 2);
        level.put("requirements", Collections.singletonMap("tasks", 10));

        Tier tier = UpgradeDefinitionParser.parseTier(level);

        assertEquals(10, tier.tasks);
    }

    @Test
    public void levelWithoutTasksKeyRequiresNoTasks() {
        Map<String, Object> level = new java.util.LinkedHashMap<>();
        level.put("value", 2);
        level.put("requirements", Collections.singletonMap("min_members", 1));

        assertEquals(0, UpgradeDefinitionParser.parseTier(level).tasks);
    }

    @Test
    public void tasksRequirementIsShownAndPassesOnlyWhenTheClanHasEnoughTasks() {
        Tier tier = new Tier(2, 0, 0, 0, 10, Collections.emptyList());

        Requirement unmet = find(UpgradesService.canUpgrade(tier, 5, 5, 9, null, Collections.emptyList()), "tasks");
        assertEquals("9/10", unmet.value);
        assertFalse(unmet.passed);

        Requirement met = find(UpgradesService.canUpgrade(tier, 5, 5, 10, null, Collections.emptyList()), "tasks");
        assertTrue(met.passed);
    }

    @Test
    public void noTasksRequirementMeansNoTasksLine() {
        Tier tier = new Tier(2, 0, 0, 0, Collections.emptyList());
        for (Requirement requirement : UpgradesService.canUpgrade(tier, 5, 5, 0, null, Collections.emptyList())) {
            assertFalse("tasks".equals(requirement.key));
        }
    }

    private static Requirement find(List<Requirement> requirements, String key) {
        for (Requirement requirement : requirements) {
            if (key.equals(requirement.key)) {
                return requirement;
            }
        }
        throw new AssertionError("no " + key + " requirement in " + requirements.size() + " entries");
    }
}
