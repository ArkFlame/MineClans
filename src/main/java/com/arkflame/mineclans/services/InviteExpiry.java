package com.arkflame.mineclans.services;

import com.arkflame.mineclans.MineClans;

public final class InviteExpiry {
    public static final String FEATURE = "invite-expiry";
    private static final int DEFAULT_MINUTES = 1440;

    private InviteExpiry() {
    }

    public static long newDeadline() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.getConfigService().isEnabled(FEATURE)) {
            return 0;
        }
        Object configured = plugin.getConfigService().get(FEATURE, "duration-minutes");
        return deadline(System.currentTimeMillis(), minutes(configured));
    }

    public static int minutes(Object configured) {
        return configured instanceof Integer && (int) configured > 0 ? (int) configured : DEFAULT_MINUTES;
    }

    static long deadline(long now, int minutes) {
        return now + minutes * 60_000L;
    }

    public static boolean active(long deadline, long now) {
        return deadline == 0 || deadline > now;
    }
}
