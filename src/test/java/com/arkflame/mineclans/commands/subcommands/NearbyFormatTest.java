package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.commands.subcommands.NearbyFormat.Entry;
import com.arkflame.mineclans.commands.subcommands.NearbyFormat.Group;
import com.arkflame.mineclans.enums.RelationType;

/** Characterizes the /factions nearby radius, distance, colour and grouping rules. */
public class NearbyFormatTest {

    @Test
    public void radiusDefaultsWhenMissingBadOrBelowOne() {
        assertEquals(1, NearbyFormat.parseRadius(null, 1));
        assertEquals(1, NearbyFormat.parseRadius("abc", 1));
        assertEquals(1, NearbyFormat.parseRadius("0", 1));
        assertEquals(1, NearbyFormat.parseRadius("-4", 1));
        assertEquals(6, NearbyFormat.parseRadius("6", 1));
    }

    @Test
    public void radiusIsPerAxisInChunks() {
        assertTrue(NearbyFormat.inRadius(0, 0, 1, -1, 1));
        assertFalse(NearbyFormat.inRadius(0, 0, 2, 0, 1));
        assertFalse(NearbyFormat.inRadius(0, 0, 0, -2, 1));
        assertTrue(NearbyFormat.inRadius(5, 5, 5, 5, 1));
    }

    @Test
    public void distanceUsesPlanarPythagoras() {
        assertEquals(5.0, NearbyFormat.distance(0, 0, 3, 4), 1e-9);
        assertEquals(5.0, NearbyFormat.distance(3, 4, 0, 0), 1e-9);
    }

    @Test
    public void distanceTextRoundsToOneDecimal() {
        assertEquals("3.1", NearbyFormat.distanceText(3.14159));
        assertEquals("2.3", NearbyFormat.distanceText(2.25));
        assertEquals("0.0", NearbyFormat.distanceText(0.0));
        assertEquals("10.0", NearbyFormat.distanceText(10.0));
    }

    @Test
    public void colourFollowsSameClanAllyEnemyAndNoClan() {
        assertEquals("&7", NearbyFormat.colorFor(false, true, false, null));
        assertEquals("&7", NearbyFormat.colorFor(true, false, false, null));
        assertEquals("&a", NearbyFormat.colorFor(true, true, true, null));
        assertEquals("&b", NearbyFormat.colorFor(true, true, false, RelationType.ALLY));
        assertEquals("&c", NearbyFormat.colorFor(true, true, false, RelationType.ENEMY));
        assertEquals("&7", NearbyFormat.colorFor(true, true, false, RelationType.TRUCE));
        assertEquals("&7", NearbyFormat.colorFor(true, true, false, null));
    }

    @Test
    public void groupsAreNamedAscendingAndPlayersNearestFirst() {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("far", 9.0, "Wolves", "&c"));
        entries.add(new Entry("alpha", 2.0, "Bears", "&a"));
        entries.add(new Entry("near", 1.0, "Wolves", "&b"));
        entries.add(new Entry("tie-first", 4.0, "Bears", "&a"));
        entries.add(new Entry("tie-second", 4.0, "Bears", "&a"));

        List<Group> groups = NearbyFormat.group(entries);
        assertEquals(2, groups.size());
        assertEquals("Bears", groups.get(0).factionName);
        assertEquals("Wolves", groups.get(1).factionName);

        List<Entry> bears = groups.get(0).players;
        assertEquals("alpha", bears.get(0).playerName);
        assertEquals("tie-first", bears.get(1).playerName);
        assertEquals("tie-second", bears.get(2).playerName);

        assertEquals("near", groups.get(1).players.get(0).playerName);
        assertEquals("far", groups.get(1).players.get(1).playerName);
    }

    @Test
    public void groupColourComesFromTheNearestMember() {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("far-ally", 8.0, "Wolves", "&b"));
        entries.add(new Entry("near-enemy", 2.0, "Wolves", "&c"));
        List<Group> groups = NearbyFormat.group(entries);
        assertEquals("&c", groups.get(0).colorCode);
    }

    @Test
    public void emptyInputGivesNoGroups() {
        assertTrue(NearbyFormat.group(new ArrayList<Entry>()).isEmpty());
    }
}
