package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Pure rules for clan kill milestones: which configured thresholds a kill count passed, and how the configured list
 * is cleaned up. No server types, so the rules run in plain unit tests.
 */
public final class KillMilestoneRules {
    /** Most thresholds read from kill-milestones.yml; later entries are ignored. */
    public static final int MAX_MILESTONES = 10;

    private static final List<Integer> DEFAULTS = Collections.unmodifiableList(Arrays.asList(10, 25, 50, 100));

    private KillMilestoneRules() {
    }

    /**
     * Cleans the configured {@code milestones} value. A missing or non-list value gives the defaults. A list keeps only
     * positive whole numbers, sorted ascending without duplicates and capped at {@link #MAX_MILESTONES}. An empty list
     * is kept as empty, which turns announcements off.
     */
    public static List<Integer> parse(Object configured) {
        if (!(configured instanceof List)) {
            return DEFAULTS;
        }
        List<Integer> cleaned = new ArrayList<>();
        for (Object entry : (List<?>) configured) {
            Integer value = toMilestone(entry);
            if (value != null && !cleaned.contains(value)) {
                cleaned.add(value);
            }
        }
        Collections.sort(cleaned);
        if (cleaned.size() > MAX_MILESTONES) {
            return Collections.unmodifiableList(new ArrayList<>(cleaned.subList(0, MAX_MILESTONES)));
        }
        return Collections.unmodifiableList(cleaned);
    }

    /**
     * Entries of the configured list that {@link #parse} drops, as text, in file order. Used for the one-time warning.
     * A missing or non-list value has no entries to report.
     */
    public static List<String> invalidEntries(Object configured) {
        List<String> invalid = new ArrayList<>();
        if (!(configured instanceof List)) {
            return invalid;
        }
        for (Object entry : (List<?>) configured) {
            if (toMilestone(entry) == null) {
                invalid.add(String.valueOf(entry));
            }
        }
        return invalid;
    }

    /** The invalid entries of {@code configured} that are not in {@code seen} yet; they are added to {@code seen}. */
    public static List<String> claimNewInvalid(Set<String> seen, Object configured) {
        List<String> fresh = new ArrayList<>();
        for (String entry : invalidEntries(configured)) {
            if (seen.add(entry)) {
                fresh.add(entry);
            }
        }
        return fresh;
    }

    /**
     * A positive whole number from a YAML entry: an integer, or a quoted string such as {@code '10'} with optional
     * surrounding spaces. Anything else gives null.
     */
    private static Integer toMilestone(Object entry) {
        int value;
        if (entry instanceof Integer) {
            value = (Integer) entry;
        } else if (entry instanceof String) {
            try {
                value = Integer.parseInt(((String) entry).trim());
            } catch (NumberFormatException notANumber) {
                return null;
            }
        } else {
            return null;
        }
        return value > 0 ? value : null;
    }

    /**
     * The milestones a clan passed when its kill count went from {@code before} to {@code after}: each threshold t with
     * before &lt; t &lt;= after, in ascending order. Nothing is reported when the count did not rise.
     */
    public static List<Integer> crossed(int before, int after, List<Integer> milestones) {
        List<Integer> reached = new ArrayList<>();
        if (after <= before || milestones == null) {
            return reached;
        }
        List<Integer> ascending = new ArrayList<>(milestones);
        Collections.sort(ascending);
        for (Integer milestone : ascending) {
            if (milestone > before && milestone <= after) {
                reached.add(milestone);
            }
        }
        return reached;
    }
}
