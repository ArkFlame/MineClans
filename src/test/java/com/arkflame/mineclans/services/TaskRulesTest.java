package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TaskRulesTest {

    @Test
    public void defaultsGiveQuestOnePointEventParticipationOnePointAndWinTwo() {
        TaskRules.Weights weights = TaskRules.Weights.DEFAULT;

        TaskRules.Credit quest = TaskRules.quest(weights);
        assertEquals(1, quest.tasks);
        assertEquals(1, quest.quests);
        assertEquals(0, quest.events);

        TaskRules.Credit participation = TaskRules.event(weights, true, false);
        assertEquals(1, participation.tasks);
        assertEquals(1, participation.events);
        assertEquals(0, participation.wins);

        // A win is worth two tasks in total, not one participation plus two.
        TaskRules.Credit win = TaskRules.event(weights, true, true);
        assertEquals(2, win.tasks);
        assertEquals(1, win.events);
        assertEquals(1, win.wins);
    }

    @Test
    public void clanThatDidNotTakePartEarnsNothing() {
        TaskRules.Credit none = TaskRules.event(TaskRules.Weights.DEFAULT, false, false);
        assertEquals(0, none.tasks);
        assertEquals(0, none.events);
        assertEquals(0, none.wins);
    }

    @Test
    public void disabledTypesEarnNothing() {
        TaskRules.Weights questsOff = TaskRules.Weights.of(false, true, 1, 1, 2);
        assertEquals(0, TaskRules.quest(questsOff).tasks);
        assertEquals(0, TaskRules.quest(questsOff).quests);

        TaskRules.Weights eventsOff = TaskRules.Weights.of(true, false, 1, 1, 2);
        assertEquals(0, TaskRules.event(eventsOff, true, true).tasks);
        assertEquals(0, TaskRules.event(eventsOff, true, true).events);
    }

    @Test
    public void tasksYmlSwitchesAndWeightsAreRead() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.loadFromString("quests:\n  enabled: false\n  weight: 3\nevents:\n  participation-weight: 0\n"
                + "  win-weight: 7\n");

        TaskRules.Weights weights = TaskService.parse(yaml);

        assertFalse(weights.quests);
        assertTrue(weights.events);
        assertEquals(3, weights.questWeight);
        assertEquals(0, weights.eventParticipation);
        assertEquals(7, weights.eventWin);
    }

    @Test
    public void configuredWeightsAreUsedAndNegativeValuesClampToZero() {
        TaskRules.Weights weights = TaskRules.Weights.of(true, true, 3, -4, 5);
        assertEquals(3, TaskRules.quest(weights).tasks);
        assertEquals(0, TaskRules.event(weights, true, false).tasks);
        assertEquals(5, TaskRules.event(weights, true, true).tasks);
    }

    private static long utc(String iso) {
        return java.time.Instant.parse(iso).toEpochMilli();
    }

    @Test
    public void zeroCapIsUnlimitedAndCapStopsAtTheLimit() {
        assertTrue(TaskRules.underCap(0, 0));
        assertTrue(TaskRules.underCap(99, 0));
        assertTrue(TaskRules.underCap(2, 3));
        assertFalse(TaskRules.underCap(3, 3));
        assertFalse(TaskRules.underCap(4, 3));
    }

    @Test
    public void dailyWindowStartsAtUtcMidnight() {
        assertEquals(utc("2026-12-04T00:00:00Z"),
                TaskRules.windowStart(TaskRules.Window.DAY, utc("2026-12-04T13:45:00Z")));
        assertEquals(utc("2026-12-04T00:00:00Z"),
                TaskRules.windowStart(TaskRules.Window.DAY, utc("2026-12-04T00:00:00Z")));
    }

    @Test
    public void weeklyWindowStartsOnTheIsoMonday() {
        // 2026-12-04 is a Friday, so its ISO week starts on Monday 2026-11-30.
        assertEquals(utc("2026-11-30T00:00:00Z"),
                TaskRules.windowStart(TaskRules.Window.WEEK, utc("2026-12-04T13:45:00Z")));
        // Sunday 2026-12-06 still belongs to the week that began on 2026-11-30.
        assertEquals(utc("2026-11-30T00:00:00Z"),
                TaskRules.windowStart(TaskRules.Window.WEEK, utc("2026-12-06T23:59:00Z")));
    }

    @Test
    public void minScoreZeroIsOffAndOneRequiresAPoint() {
        assertFalse(TaskRules.meetsMinScore(0, 1));
        assertTrue(TaskRules.meetsMinScore(1, 1));
        assertTrue(TaskRules.meetsMinScore(0, 0));
        assertFalse(TaskRules.meetsMinScore(9, 10));
        assertTrue(TaskRules.meetsMinScore(10, 10));
    }
}
