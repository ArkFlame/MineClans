package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.EventObjectiveType;
import com.arkflame.mineclans.models.Faction;

/**
 * Characterizes scoring and objective completion on ClanEvent without starting it:
 * finishing an active event calls Bukkit and MineClans, so those paths stay untested here.
 */
public class ClanEventScoringTest {

    private static ClanEvent event(Map<EventObjectiveType, Integer> targets) {
        return new ClanEvent(new EventConfig("n", "d", targets, Collections.emptyList(), 0));
    }

    private static Map<EventObjectiveType, Integer> targets() {
        Map<EventObjectiveType, Integer> targets = new EnumMap<>(EventObjectiveType.class);
        targets.put(EventObjectiveType.FACTION_KILL, 2);
        targets.put(EventObjectiveType.MOB_KILL, 3);
        return targets;
    }

    private static Faction faction() {
        return new Faction(UUID.randomUUID());
    }

    @Test
    public void increaseScoreAddsPointsToTheNamedObjective() {
        ClanEvent event = event(targets());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 2);
        assertEquals(2, event.getScore(EventObjectiveType.MOB_KILL, f));
        assertEquals(0, event.getScore(EventObjectiveType.FACTION_KILL, f));
    }

    @Test
    public void nullFactionZeroPointsAndUnknownObjectiveAreNoOps() {
        ClanEvent event = event(targets());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.MOB_KILL, null, 5);
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 0);
        event.increaseScore(EventObjectiveType.DIAMOND_MINE, f, 5);
        assertEquals(0, event.getScore(EventObjectiveType.MOB_KILL, f));
        assertEquals(0, event.getScore(EventObjectiveType.DIAMOND_MINE, f));
        assertEquals(0, event.getScore(EventObjectiveType.MOB_KILL, null));
    }

    @Test
    public void hasCompletedObjectivesRequiresEveryObjective() {
        ClanEvent event = event(targets());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.FACTION_KILL, f, 2);
        assertFalse(event.hasCompletedObjectives(f));
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 3);
        assertTrue(event.hasCompletedObjectives(f));
    }

    @Test
    public void completingObjectivesWhileInactiveNeverStartsOrFinishes() {
        // finish() is a no-op while inactive, so no Bukkit call is reached.
        ClanEvent event = event(targets());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.FACTION_KILL, f, 2);
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 3);
        assertTrue(event.hasCompletedObjectives(f));
        assertFalse(event.isActive());
    }

    @Test
    public void resetScoresKeepsObjectivesButClearsProgress() {
        ClanEvent event = event(targets());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 3);
        event.resetScores();
        assertEquals(0, event.getScore(EventObjectiveType.MOB_KILL, f));
        assertEquals(2, event.getObjectives().size());
    }

    @Test
    public void addObjectiveReplacesSameTypeInsteadOfDuplicating() {
        ClanEvent event = event(targets());
        event.addObjective(new EventObjective(EventObjectiveType.MOB_KILL, 9));
        assertEquals(2, event.getObjectives().size());
        Faction f = faction();
        event.increaseScore(EventObjectiveType.MOB_KILL, f, 3);
        assertFalse(event.hasCompletedObjectives(f));
    }

    @Test
    public void eventWithNoObjectivesHasNothingToScore() {
        ClanEvent event = event(Collections.emptyMap());
        assertTrue(event.getObjectives().isEmpty());
        // Vacuous completion: with no objectives every faction counts as complete.
        assertTrue(event.hasCompletedObjectives(faction()));
    }
}
