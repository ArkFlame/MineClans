package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.enums.EventObjectiveType;

public class BaseRevealHintsTest {

    private static List<BaseRevealRules.Home> homes(BaseRevealRules.Home... entries) {
        List<BaseRevealRules.Home> list = new ArrayList<>();
        Collections.addAll(list, entries);
        return list;
    }

    @Test
    public void hintLinesAreNearestFirstAndCapped() {
        List<BaseRevealRules.Home> homes = homes(
                new BaseRevealRules.Home("far", 300, 0),
                new BaseRevealRules.Home("near", 10, 0),
                new BaseRevealRules.Home("mid", 0, 50),
                new BaseRevealRules.Home("edge", -90, 0));
        List<String> lines = BaseRevealRules.hintLines(homes, 0, 0, 0f, BaseRevealRules.HINT_COUNT);
        assertEquals(3, lines.size());
        assertTrue("nearest is listed first: " + lines.get(0), lines.get(0).endsWith(" near 10m"));
        assertTrue(lines.get(1).endsWith(" mid 50m"));
        assertTrue(lines.get(2).endsWith(" edge 90m"));
    }

    @Test
    public void arrowsFollowTheViewerYaw() {
        // Yaw 0 faces +z. A home straight ahead (+z) gets the front arrow; one on the right (-x) gets the right arrow.
        List<String> ahead = BaseRevealRules.hintLines(homes(new BaseRevealRules.Home("ahead", 0, 20)), 0, 0, 0f, 1);
        assertTrue(ahead.get(0).startsWith("▲ ahead "));
        List<String> right = BaseRevealRules.hintLines(homes(new BaseRevealRules.Home("right", -20, 0)), 0, 0, 0f, 1);
        assertTrue(right.get(0).startsWith("► right "));
    }

    @Test
    public void emptyOrZeroLimitGivesNoLines() {
        assertTrue(BaseRevealRules.hintLines(homes(), 0, 0, 0f, 3).isEmpty());
        assertTrue(BaseRevealRules.hintLines(homes(new BaseRevealRules.Home("a", 1, 1)), 0, 0, 0f, 0).isEmpty());
        assertTrue(BaseRevealRules.hintLines(null, 0, 0, 0f, 3).isEmpty());
    }

    @Test
    public void distanceIsRoundedDownAndTieBreaksByName() {
        List<String> lines = BaseRevealRules.hintLines(
                homes(new BaseRevealRules.Home("zeta", 0, 7.9), new BaseRevealRules.Home("alpha", 7.9, 0)),
                0, 0, 0f, 5);
        assertTrue("tie goes to the name that sorts first: " + lines, lines.get(0).endsWith(" alpha 7m"));
        assertTrue(lines.get(1).endsWith(" zeta 7m"));
    }

    @Test
    public void baseRevealModeIsParsedIntoTheConfig() {
        EventConfig plain = new EventConfig("Plain", "d", new java.util.HashMap<EventObjectiveType, Integer>(),
                new ArrayList<String>(), 0, null);
        EventConfig reveal = new EventConfig("Reveal", "d", new java.util.HashMap<EventObjectiveType, Integer>(),
                new ArrayList<String>(), 0, null, true);
        assertEquals(false, plain.isBaseReveal());
        assertEquals(true, reveal.isBaseReveal());
        assertEquals(false, reveal.isBloodbath());
    }
}
