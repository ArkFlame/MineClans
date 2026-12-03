package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.bukkit.ChatColor;
import org.junit.Test;

import com.arkflame.mineclans.enums.EventObjectiveType;
import com.arkflame.mineclans.models.Faction;

/** Objective progress maths: completion, percentage and the progress bar a player sees. */
public class EventObjectiveProgressTest {

    private static Faction clan() {
        return new Faction(UUID.randomUUID());
    }

    private static int countOf(String bar, char symbol) {
        int count = 0;
        for (char c : bar.toCharArray()) {
            if (c == symbol) {
                count++;
            }
        }
        return count;
    }

    @Test
    public void completionNeedsTheTargetScore() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 3);
        Faction clan = clan();
        objective.increaseScore(clan, 2);
        assertFalse(objective.isCompleted(clan));
        objective.increaseScore(clan, 1);
        assertTrue(objective.isCompleted(clan));
    }

    @Test
    public void percentageIsRoundedToOneDecimal() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 3);
        Faction clan = clan();
        objective.increaseScore(clan, 1);

        assertEquals(33.3, objective.getProgressPercentage(clan), 0.0);
    }

    @Test
    public void halfwayProgressBarIsHalfGreenHalfRed() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 10);
        Faction clan = clan();
        objective.increaseScore(clan, 5);

        String bar = objective.getProgressBar(clan, 10);

        assertEquals(ChatColor.GREEN + "|||||" + ChatColor.RED + "|||||", bar);
    }

    @Test
    public void progressBarNeverExceedsItsLengthWhenTheTargetIsPassed() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 100);
        Faction clan = clan();
        objective.increaseScore(clan, 150);

        String bar = objective.getProgressBar(clan, 10);

        assertEquals("a full bar is exactly the bar length, never longer", 10, countOf(bar, '|'));
    }

    @Test
    public void percentageIsClampedToOneHundredWhenTheTargetIsPassed() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 100);
        Faction clan = clan();
        objective.increaseScore(clan, 150);

        assertEquals(100.0, objective.getProgressPercentage(clan), 0.0);
    }

    @Test
    public void zeroTargetIsAlreadyDoneAndNeverDividesByZero() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 0);
        Faction clan = clan();

        assertTrue(objective.isCompleted(clan));
        assertEquals("no NaN or infinity for a zero target", 100.0, objective.getProgressPercentage(clan), 0.0);
    }

    @Test
    public void progressTextShowsScoreAndTarget() {
        EventObjective objective = new EventObjective(EventObjectiveType.MOB_KILL, 8);
        Faction clan = clan();
        objective.increaseScore(clan, 3);

        assertEquals("3/8", objective.getProgress(clan));
    }
}
