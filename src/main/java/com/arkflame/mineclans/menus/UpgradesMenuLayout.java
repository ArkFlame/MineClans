package com.arkflame.mineclans.menus;

/**
 * Pure slot math for the upgrades menu, so every inventory size lays out the same way and the rules can be
 * tested without a server. The border is the outer ring; icons sit on the middle row of the inner area and
 * are centred on column 4 of the 9-wide grid. The close button sits centred on the bottom row.
 */
final class UpgradesMenuLayout {
    static final int COLUMNS = 9;
    static final int CENTRE_COLUMN = 4;
    /** Inner columns run 1..7 because the border owns columns 0 and 8. */
    static final int MAX_ICONS = 7;

    private UpgradesMenuLayout() {}

    /**
     * Slots for {@code count} icons on the middle inner row of a {@code size}-slot menu. Up to four icons are
     * spaced two columns apart, so four land on columns 1, 3, 5, 7; five to seven are spaced one column apart.
     * Six icons cannot be mirrored inside columns 1..7, so they sit half a column right of centre.
     *
     * @throws IllegalArgumentException when the size is not a whole number of rows between 27 and 54, or when
     *         the count does not fit the inner row
     */
    static int[] iconSlots(int size, int count) {
        int rows = rows(size);
        if (count < 0 || count > MAX_ICONS) {
            throw new IllegalArgumentException("upgrades menu fits 0.." + MAX_ICONS + " icons, got " + count);
        }
        int row = middleRow(rows);
        int spacing = count <= 4 ? 2 : 1;
        int start = CENTRE_COLUMN - (count - 1) * spacing / 2;
        int[] slots = new int[count];
        for (int i = 0; i < count; i++) {
            slots[i] = row * COLUMNS + start + i * spacing;
        }
        return slots;
    }

    /** Default close slot: centred on the bottom row, which is the last row of the border. */
    static int closeSlot(int size) {
        int rows = rows(size);
        return (rows - 1) * COLUMNS + CENTRE_COLUMN;
    }

    /** Middle of the inner rows (rows 1..rows-2), rounded toward the top so 3-row menus use row 1. */
    static int middleRow(int rows) {
        return (rows - 1) / 2;
    }

    static int rows(int size) {
        if (size < 27 || size > 54 || size % COLUMNS != 0) {
            throw new IllegalArgumentException("menu size must be 27, 36, 45 or 54, got " + size);
        }
        return size / COLUMNS;
    }
}
