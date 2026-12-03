package com.arkflame.mineclans.features;

/**
 * Pure slot rules for the homes dashboard: which kind of button each home slot shows, and where
 * its companion button sits. Home slots are {@link HomesFeature#HOME_SLOTS}; the button for a home
 * slot sits one row (9 slots) below it.
 */
final class HomesMenuLayout {
    enum Cell {
        /** A saved home: bed item, click teleports. */
        HOME,
        /** An unlocked empty slot: set-home button. */
        SET,
        /** A slot beyond the clan's slot count: locked button. */
        LOCKED
    }

    private HomesMenuLayout() {
    }

    /**
     * What the dashboard shows at dashboard index {@code index} (0-based position in HOME_SLOTS).
     *
     * @param homeCount saved homes, filled from the first index upwards
     * @param unlocked usable slots for the clan
     */
    static Cell cellFor(int index, int homeCount, int unlocked) {
        if (index < homeCount) {
            return Cell.HOME;
        }
        if (index < unlocked) {
            return Cell.SET;
        }
        return Cell.LOCKED;
    }

    /** The companion button slot under a home slot. */
    static int buttonSlot(int homeSlot) {
        return homeSlot + 9;
    }
}
