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
}
