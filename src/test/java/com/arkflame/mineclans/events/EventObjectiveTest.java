package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.EventObjectiveType;
import com.arkflame.mineclans.models.Faction;

public class EventObjectiveTest {

    private static Faction faction() {
        return new Faction(UUID.randomUUID());
    }

    @Test
    public void scoresAccumulatePerFactionAndStayIndependent() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 10);
        Faction a = faction();
        Faction b = faction();
        objective.increaseScore(a, 3);
        objective.increaseScore(a, 2);
        objective.increaseScore(b, 1);
        assertEquals(5, objective.getScore(a));
        assertEquals(1, objective.getScore(b));
        assertEquals(0, objective.getScore(faction()));
    }

    @Test
    public void completedExactlyAtTargetNotBelow() {
        EventObjective objective = new EventObjective(EventObjectiveType.FISHING, 4);
        Faction f = faction();
        objective.increaseScore(f, 3);
        assertFalse(objective.isCompleted(f));
        objective.increaseScore(f, 1);
        assertTrue(objective.isCompleted(f));
    }

    @Test
    public void resetScoresClearsEveryFaction() {
        EventObjective objective = new EventObjective(EventObjectiveType.WOOD_MINE, 2);
        Faction f = faction();
        objective.increaseScore(f, 2);
        objective.resetScores();
        assertEquals(0, objective.getScore(f));
        assertFalse(objective.isCompleted(f));
    }

    @Test
    public void progressTextAndPercentage() {
        EventObjective objective = new EventObjective(EventObjectiveType.BLOCK_MINE, 4);
        Faction f = faction();
        objective.increaseScore(f, 1);
        assertEquals("1/4", objective.getProgress(f));
        assertEquals(25.0, objective.getProgressPercentage(f), 0.0001);
    }

    @Test
    public void progressPercentageRoundsToOneDecimal() {
        EventObjective objective = new EventObjective(EventObjectiveType.BLOCK_MINE, 3);
        Faction f = faction();
        objective.increaseScore(f, 1);
        assertEquals(33.3, objective.getProgressPercentage(f), 0.0001);
    }

    @Test
    public void progressBarSplitsByPercentage() {
        EventObjective objective = new EventObjective(EventObjectiveType.CROP_HARVEST, 4);
        Faction f = faction();
        objective.increaseScore(f, 1);
        // 25% of 10 segments is 2 filled, 8 remaining.
        assertEquals(EventObjective.generateProgressBar(2, 8), objective.getProgressBar(f, 10));
    }

    @Test
    public void fromConfigBuildsOneObjectivePerEntry() {
        java.util.Map<EventObjectiveType, Integer> targets = new java.util.EnumMap<>(EventObjectiveType.class);
        targets.put(EventObjectiveType.DIAMOND_MINE, 7);
        EventConfig config = new EventConfig("n", "d", targets, java.util.Collections.emptyList(), 0);
        EventObjective[] built = EventObjective.fromConfig(config);
        assertEquals(1, built.length);
        assertEquals(EventObjectiveType.DIAMOND_MINE, built[0].getType());
        assertEquals(7, built[0].getTargetScore());
    }
}
