package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** Layout rules every framed, paged menu shares. Pure slot math, no server. */
public class MenuStyleLayoutTest {
    private static final int[] ROW_COUNTS = {3, 4, 5, 6};

    @Test
    public void questsNavigationKeepsItsOriginalBottomRowSlots() {
        assertArrayEquals(new int[] {48, 49, 50}, MenuStyle.navSlots(6));
    }

    @Test
    public void navSlotsSitOnTheBottomRowCentredOnColumnFour() {
        for (int rows : ROW_COUNTS) {
            int[] nav = MenuStyle.navSlots(rows);
            int bottom = (rows - 1) * 9;
            assertEquals("previous on the bottom row, column 3", bottom + 3, nav[0]);
            assertEquals("page indicator centred, column 4", bottom + 4, nav[1]);
            assertEquals("next on the bottom row, column 5", bottom + 5, nav[2]);
        }
    }

    @Test
    public void contentNeverTouchesTheBorderRingOrTheNavigationRow() {
        for (int rows : ROW_COUNTS) {
            Set<Integer> nav = toSet(MenuStyle.navSlots(rows));
            for (int slot : MenuStyle.innerSlots(rows)) {
                assertFalse("inner slot " + slot + " is on the border of " + rows + " rows",
                        MenuStyle.isBorder(slot, rows));
                assertFalse("inner slot " + slot + " collides with navigation", nav.contains(slot));
                assertTrue("inner slot " + slot + " is outside a " + rows + "-row menu",
                        slot >= 0 && slot < rows * 9);
            }
        }
    }

    @Test
    public void innerGridHasSevenColumnsForEveryInnerRow() {
        for (int rows : ROW_COUNTS) {
            int[] inner = MenuStyle.innerSlots(rows);
            assertEquals("(rows - 2) inner rows of 7 columns", (rows - 2) * 7, inner.length);
            assertEquals("no slot is listed twice", inner.length, toSet(inner).size());
            for (int slot : inner) {
                int column = slot % 9;
                assertTrue("column " + column + " is an inner column", column >= 1 && column <= 7);
            }
        }
    }

    @Test
    public void borderRingIsExactlyTheOuterSlots() {
        for (int rows : ROW_COUNTS) {
            int size = rows * 9;
            int border = 0;
            for (int slot = 0; slot < size; slot++) {
                if (MenuStyle.isBorder(slot, rows)) {
                    border++;
                }
            }
            assertEquals("outer ring of " + rows + " rows", size - (rows - 2) * 7, border);
        }
    }

    @Test
    public void innerAndBorderPartitionEveryRowCount() {
        for (int rows : ROW_COUNTS) {
            Set<Integer> inner = toSet(MenuStyle.innerSlots(rows));
            for (int slot = 0; slot < rows * 9; slot++) {
                assertFalse("slot " + slot + " is both inner and border",
                        inner.contains(slot) && MenuStyle.isBorder(slot, rows));
            }
        }
    }

    @Test
    public void paletteCodesAreDistinctAmpersandCodes() {
        String[] palette = {MenuStyle.TITLE, MenuStyle.LABEL, MenuStyle.VALUE, MenuStyle.MET, MenuStyle.UNMET};
        Set<String> seen = new HashSet<>();
        for (String code : palette) {
            assertEquals("two characters", 2, code.length());
            assertEquals("ampersand prefix", '&', code.charAt(0));
            assertTrue("one code per role: " + code, seen.add(code));
        }
    }

    private static Set<Integer> toSet(int[] values) {
        Set<Integer> out = new HashSet<>();
        for (int value : values) {
            out.add(value);
        }
        return out;
    }
}
