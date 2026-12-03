package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class UpgradesMenuLayoutTest {
    private static final int[] SIZES = {27, 36, 45, 54};

    @Test
    public void fourIconsOnFiveRowMenuKeepTheOriginalCentredSlots() {
        assertArrayEquals(new int[] {19, 21, 23, 25}, UpgradesMenuLayout.iconSlots(45, 4));
    }

    @Test
    public void iconsUseTheMiddleInnerRowOfEverySize() {
        assertArrayEquals(new int[] {10, 12, 14, 16}, UpgradesMenuLayout.iconSlots(27, 4));
        assertArrayEquals(new int[] {10, 12, 14, 16}, UpgradesMenuLayout.iconSlots(36, 4));
        assertArrayEquals(new int[] {19, 21, 23, 25}, UpgradesMenuLayout.iconSlots(45, 4));
        assertArrayEquals(new int[] {19, 21, 23, 25}, UpgradesMenuLayout.iconSlots(54, 4));
    }

    @Test
    public void closeButtonIsCentredOnTheBottomRow() {
        assertEquals(22, UpgradesMenuLayout.closeSlot(27));
        assertEquals(31, UpgradesMenuLayout.closeSlot(36));
        assertEquals(40, UpgradesMenuLayout.closeSlot(45));
        assertEquals(49, UpgradesMenuLayout.closeSlot(54));
    }

    @Test
    public void everyCountStaysInsideTheInnerAreaAndAvoidsTheCloseButton() {
        for (int size : SIZES) {
            int rows = size / 9;
            int close = UpgradesMenuLayout.closeSlot(size);
            for (int count = 0; count <= UpgradesMenuLayout.MAX_ICONS; count++) {
                int[] slots = UpgradesMenuLayout.iconSlots(size, count);
                assertEquals(count, slots.length);
                Set<Integer> unique = new HashSet<>();
                for (int slot : slots) {
                    int row = slot / 9;
                    int column = slot % 9;
                    assertTrue(size + "/" + count + " slot " + slot + " is on the border",
                            row >= 1 && row <= rows - 2 && column >= 1 && column <= 7);
                    assertTrue("duplicate slot " + slot, unique.add(slot));
                    assertFalse(slot == close);
                }
            }
        }
    }

    @Test
    public void groupsAreMirroredAroundTheCentreColumnExceptSixIcons() {
        for (int size : SIZES) {
            for (int count = 1; count <= UpgradesMenuLayout.MAX_ICONS; count++) {
                if (count == 6) {
                    continue;
                }
                int[] slots = UpgradesMenuLayout.iconSlots(size, count);
                int first = slots[0] % 9;
                int last = slots[count - 1] % 9;
                assertEquals(size + "/" + count + " is not centred", 8, first + last);
            }
        }
    }

    @Test
    public void rowSpacingIsTwoForFourOrFewerAndOneForMore() {
        assertArrayEquals(new int[] {22}, UpgradesMenuLayout.iconSlots(45, 1));
        assertArrayEquals(new int[] {21, 23}, UpgradesMenuLayout.iconSlots(45, 2));
        assertArrayEquals(new int[] {20, 22, 24}, UpgradesMenuLayout.iconSlots(45, 3));
        assertArrayEquals(new int[] {20, 21, 22, 23, 24}, UpgradesMenuLayout.iconSlots(45, 5));
        assertArrayEquals(new int[] {19, 20, 21, 22, 23, 24, 25}, UpgradesMenuLayout.iconSlots(45, 7));
    }

    @Test
    public void rejectsSizesThatAreNotMenuSizes() {
        for (int size : new int[] {0, 9, 26, 28, 63, 72}) {
            try {
                UpgradesMenuLayout.closeSlot(size);
                fail("accepted size " + size);
            } catch (IllegalArgumentException expected) {
                // expected
            }
        }
    }

    @Test
    public void rejectsMoreIconsThanTheInnerRowHolds() {
        try {
            UpgradesMenuLayout.iconSlots(54, UpgradesMenuLayout.MAX_ICONS + 1);
            fail("accepted eight icons");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }
}
