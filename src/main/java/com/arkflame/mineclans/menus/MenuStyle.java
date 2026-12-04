package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;

import com.arkflame.mineclans.modernlib.menus.items.MenuItem;

/**
 * The shared look of the plugin's chest menus, defined once: the colour palette for titles and lore, the grey filler
 * pane, and the slot rules for the bottom navigation row and the inner content grid. Every slot rule is pure math on
 * the row count, so the layout tests run without a server.
 *
 * <p>Layout rules shared by every paged or framed menu: a 9-wide grid, a one-slot border ring, content on the inner
 * columns 1..7 only, and page controls on the bottom row at columns 3 (previous), 4 (page) and 5 (next).
 */
public final class MenuStyle {
    /** Item and section titles. */
    public static final String TITLE = "&6";
    /** Lore labels and descriptions. */
    public static final String LABEL = "&7";
    /** Lore values that have no met or unmet state. */
    public static final String VALUE = "&f";
    /** A requirement the viewer meets. */
    public static final String MET = "&a";
    /** A requirement the viewer does not meet. */
    public static final String UNMET = "&c";

    public static final int COLUMNS = 9;
    /** Legacy (pre-1.13) data value of the grey filler pane. */
    public static final short FILLER_DATA = 7;

    private MenuStyle() {}

    /** Previous, page and next slots on the bottom row of a {@code rows}-row menu, in that order. */
    public static int[] navSlots(int rows) {
        int bottom = (rows - 1) * COLUMNS;
        return new int[] {bottom + 3, bottom + 4, bottom + 5};
    }

    /** Inner content slots, row by row: rows 1..rows-2, columns 1..7. Never touches the border ring. */
    public static int[] innerSlots(int rows) {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row <= rows - 2; row++) {
            for (int column = 1; column <= COLUMNS - 2; column++) {
                slots.add(row * COLUMNS + column);
            }
        }
        int[] out = new int[slots.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = slots.get(i);
        }
        return out;
    }

    /** True for a slot of the outer ring: the top and bottom rows, and the first and last column. */
    public static boolean isBorder(int slot, int rows) {
        int row = slot / COLUMNS;
        int column = slot % COLUMNS;
        return row == 0 || row == rows - 1 || column == 0 || column == COLUMNS - 1;
    }

    /** The grey filler pane with a blank name: the modern pane where it exists, else the legacy grey glass. */
    public static MenuItem filler() {
        Material pane = Material.getMaterial("GRAY_STAINED_GLASS_PANE");
        short data = 0;
        if (pane == null) {
            pane = Material.getMaterial("STAINED_GLASS_PANE");
            data = FILLER_DATA;
        }
        return new MenuItem(pane, 1, data, " ");
    }
}
