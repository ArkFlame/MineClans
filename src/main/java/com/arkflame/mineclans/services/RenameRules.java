package com.arkflame.mineclans.services;

import java.util.Locale;

/**
 * Pure rules for /f rename: the cooldown, the cost check and whether a database error is a name clash. No Bukkit,
 * Vault or database calls, so every branch is tested on the host.
 */
public final class RenameRules {

    /** What the renamer must do before the clan is renamed. */
    public enum Charge { FREE, PAID, NO_ECONOMY, INSUFFICIENT }

    private RenameRules() {
    }

    /** True while a rename made at {@code lastRename} still blocks another. A clan never renamed is not in cooldown. */
    public static boolean inCooldown(long lastRename, long now, long cooldownMillis) {
        return cooldownMillis > 0 && lastRename > 0 && now - lastRename < cooldownMillis;
    }

    /** A cost that is NaN, infinite or negative is free, so a bad config never charges or pays out. */
    public static double cost(double configured) {
        return Double.isNaN(configured) || Double.isInfinite(configured) || configured < 0 ? 0 : configured;
    }

    /** A free rename needs nothing. A paid one needs an economy and enough money. */
    public static Charge decideCharge(double cost, boolean hasEconomy, boolean canAfford) {
        if (cost(cost) <= 0) {
            return Charge.FREE;
        }
        if (!hasEconomy) {
            return Charge.NO_ECONOMY;
        }
        return canAfford ? Charge.PAID : Charge.INSUFFICIENT;
    }

    /**
     * True when a database error says a UNIQUE name was already taken. Integrity-constraint SQL states (23000 on MySQL,
     * 19 on SQLite) and the usual duplicate wording both count.
     */
    public static boolean isNameClash(String sqlState, String message) {
        if (sqlState != null && (sqlState.startsWith("23") || sqlState.startsWith("19"))) {
            return true;
        }
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("duplicate") || lower.contains("unique constraint") || lower.contains("unique");
    }
}
