package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * Pure tier rules for {@code /f achievements}. An achievement is a threshold on a clan number that already exists
 * (kills, level, claimed chunks, members), so nothing is stored: a tier is earned exactly while the number is at or
 * above it. Thresholds come from achievements.yml and are cleaned by {@link #parse}.
 */
public final class ClanAchievementRules {

    /** At most this many thresholds are read per track; the rest of a long list is ignored. */
    public static final int MAX_TIERS = 10;

    private ClanAchievementRules() {
    }

    /**
     * Cleans a raw config list: numbers and numeric strings only, positive, distinct, ascending, and at most
     * {@link #MAX_TIERS} values after sorting. A null or unreadable list gives an empty list.
     */
    public static List<Integer> parse(List<?> raw) {
        if (raw == null) {
            return Collections.emptyList();
        }
        TreeSet<Integer> sorted = new TreeSet<>();
        for (Object item : raw) {
            Integer value = thresholdOf(item);
            if (value != null && value > 0) {
                sorted.add(value);
            }
        }
        List<Integer> tiers = new ArrayList<>();
        for (Integer value : sorted) {
            if (tiers.size() == MAX_TIERS) {
                break;
            }
            tiers.add(value);
        }
        return Collections.unmodifiableList(tiers);
    }

    /** The thresholds at or below {@code value}, ascending. */
    public static List<Integer> earned(long value, List<Integer> tiers) {
        List<Integer> out = new ArrayList<>();
        for (Integer tier : tiers) {
            if (value >= tier) {
                out.add(tier);
            }
        }
        return out;
    }

    /** The smallest threshold above {@code value}, or -1 when every tier is already earned. */
    public static int next(long value, List<Integer> tiers) {
        for (Integer tier : tiers) {
            if (value < tier) {
                return tier;
            }
        }
        return -1;
    }

    /** The threshold a raw entry stands for: a number, a numeric string, or a map with an {@code at} key. */
    static Integer thresholdOf(Object item) {
        if (item instanceof java.util.Map) {
            return toInt(((java.util.Map<?, ?>) item).get("at"));
        }
        return toInt(item);
    }

    private static Integer toInt(Object item) {
        if (item instanceof Integer) {
            return (Integer) item;
        }
        if (item instanceof Long) {
            long value = (Long) item;
            return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
        }
        if (item instanceof String) {
            try {
                return Integer.parseInt(((String) item).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
