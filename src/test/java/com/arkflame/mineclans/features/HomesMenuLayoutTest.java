package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import com.arkflame.mineclans.features.HomesMenuLayout.Cell;

/** Characterizes the homes dashboard slot layout that HomesFeature.HomesMenu.render used to inline. */
public class HomesMenuLayoutTest {

    @Test
    public void savedHomesFillFromTheFirstSlotThenSetThenLocked() {
        // 2 homes, 4 unlocked, 7 dashboard positions.
        Cell[] expected = {Cell.HOME, Cell.HOME, Cell.SET, Cell.SET, Cell.LOCKED, Cell.LOCKED, Cell.LOCKED};
        for (int i = 0; i < expected.length; i++) {
            assertEquals("index " + i, expected[i], HomesMenuLayout.cellFor(i, 2, 4));
        }
    }

    @Test
    public void homesBeyondUnlockedStillShowAsHomes() {
        assertEquals(Cell.HOME, HomesMenuLayout.cellFor(3, 5, 1));
        assertEquals(Cell.LOCKED, HomesMenuLayout.cellFor(1, 0, 1));
    }

    @Test
    public void emptyClanShowsSetOnlyOnUnlockedSlots() {
        assertEquals(Cell.SET, HomesMenuLayout.cellFor(0, 0, 1));
        assertEquals(Cell.LOCKED, HomesMenuLayout.cellFor(1, 0, 1));
    }

    @Test
    public void buttonSitsOneRowBelowItsHomeSlot() {
        assertEquals(19, HomesMenuLayout.buttonSlot(10));
        assertEquals(25, HomesMenuLayout.buttonSlot(16));
    }

    @Test
    public void homeRowButtonsStayInsideFourRowsAndDoNotCollide() {
        Set<Integer> used = new HashSet<>();
        int[] homeSlots = HomesFeature.HOME_SLOTS;
        // Fixed decorations in HomesMenu.render: info banner 4, close button 31 by default.
        used.add(4);
        used.add(31);
        for (int homeSlot : homeSlots) {
            int button = HomesMenuLayout.buttonSlot(homeSlot);
            assertTrue("button " + button + " outside 4 rows", button >= 0 && button < 36);
            assertTrue("home slot " + homeSlot + " collides", used.add(homeSlot));
            assertTrue("button " + button + " collides", used.add(button));
        }
        assertEquals(homeSlots.length, HomesFeature.MAX_SLOTS);
    }
}
