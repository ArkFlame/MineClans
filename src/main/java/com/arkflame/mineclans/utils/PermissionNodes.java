package com.arkflame.mineclans.utils;

/**
 * Builds the permission nodes whose suffix comes from a config value.
 *
 * <p>Java's {@code double} to {@code String} conversion writes whole numbers with a
 * fraction ({@code 2.0}), but {@code plugin.yml} declares {@code mineclans.power-multiplier.2}.
 * Building the node by string concatenation therefore never matched a declared node, so
 * a player holding the declared node never earned the multiplier. Whole values are
 * written without a fraction here.
 */
public final class PermissionNodes {
    public static final String POWER_MULTIPLIER_PREFIX = "mineclans.power-multiplier.";
    public static final String POWER_PREFIX = "mineclans.power.";

    private PermissionNodes() {
    }

    public static String powerMultiplier(double multiplier) {
        return POWER_MULTIPLIER_PREFIX + suffix(multiplier);
    }

    public static String power(int tier) {
        return POWER_PREFIX + tier;
    }

    static String suffix(double value) {
        if (!Double.isFinite(value)) {
            return Double.toString(value);
        }
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }
}
