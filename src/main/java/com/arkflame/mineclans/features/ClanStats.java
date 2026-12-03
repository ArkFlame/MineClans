package com.arkflame.mineclans.features;

import java.util.Locale;

/** Pure formatting and counting rules for /f stats. Runs without a server. */
public final class ClanStats {
    private ClanStats() {
    }

    /** Kill/death ratio with two decimals. With no deaths the kill count is the ratio. */
    public static String ratio(int kills, int deaths) {
        if (deaths <= 0) {
            return String.format(Locale.ROOT, "%d.00", Math.max(0, kills));
        }
        return String.format(Locale.ROOT, "%.2f", (double) Math.max(0, kills) / deaths);
    }

    /** Bank balance with two decimals, never negative text. */
    public static String money(double balance) {
        return String.format(Locale.ROOT, "%.2f", Math.max(0.0, balance));
    }

    /** Counts entries that are true, e.g. members currently online. */
    public static int countOnline(boolean... online) {
        int count = 0;
        for (boolean flag : online) {
            if (flag) {
                count++;
            }
        }
        return count;
    }
}
