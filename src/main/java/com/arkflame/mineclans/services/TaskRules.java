package com.arkflame.mineclans.services;

/**
 * Pure rules for the clan task counter: which completions count and how many tasks each one is worth. No Bukkit and
 * no database access, so it is tested directly.
 */
public final class TaskRules {

    private TaskRules() {
    }

    /** Per-type switches and weights, read from tasks.yml. Negative weights are clamped to zero. */
    public static final class Weights {
        public static final Weights DEFAULT = new Weights(true, true, 1, 1, 2);

        public final boolean quests;
        public final boolean events;
        /** Tasks credited for one completed clan quest. */
        public final int questWeight;
        /** Tasks credited for taking part in an event that the clan did not win. */
        public final int eventParticipation;
        /** Total tasks credited for winning an event (replaces the participation credit, it is not added to it). */
        public final int eventWin;

        private Weights(boolean quests, boolean events, int questWeight, int eventParticipation, int eventWin) {
            this.quests = quests;
            this.events = events;
            this.questWeight = questWeight;
            this.eventParticipation = eventParticipation;
            this.eventWin = eventWin;
        }

        public static Weights of(boolean quests, boolean events, int questWeight, int eventParticipation,
                int eventWin) {
            return new Weights(quests, events, Math.max(0, questWeight), Math.max(0, eventParticipation),
                    Math.max(0, eventWin));
        }
    }

    /**
     * Per-period caps and the event minimum, read from tasks.yml. Zero caps mean unlimited; a zero minimum turns the
     * event minimum off. Negative values are clamped to zero.
     */
    public static final class Limits {
        public static final Limits DEFAULT = new Limits(0, 0, 1);
        /** Most completions one clan may count per UTC day; 0 is unlimited. */
        public final int dailyCap;
        /** Most completions one clan may count per ISO week; 0 is unlimited. */
        public final int weeklyCap;
        /** Points a clan needs in an event run to count as a participant; 0 is off. */
        public final int eventMinScore;

        private Limits(int dailyCap, int weeklyCap, int eventMinScore) {
            this.dailyCap = dailyCap;
            this.weeklyCap = weeklyCap;
            this.eventMinScore = eventMinScore;
        }

        public static Limits of(int dailyCap, int weeklyCap, int eventMinScore) {
            return new Limits(Math.max(0, dailyCap), Math.max(0, weeklyCap), Math.max(0, eventMinScore));
        }
    }

    /** What one completion adds to a clan's counters. All zero means nothing is recorded. */
    public static final class Credit {
        public static final Credit NONE = new Credit(0, 0, 0, 0);

        public final int tasks;
        public final int quests;
        public final int events;
        public final int wins;

        public Credit(int tasks, int quests, int events, int wins) {
            this.tasks = tasks;
            this.quests = quests;
            this.events = events;
            this.wins = wins;
        }

        public boolean isNone() {
            return tasks == 0 && quests == 0 && events == 0 && wins == 0;
        }
    }

    /** The period a per-period cap counts over: a UTC day or an ISO week (Monday to Sunday, UTC). */
    public enum Window {
        DAY, WEEK
    }

    /**
     * Start of the window that contains {@code nowMillis}, in epoch milliseconds (UTC). A day starts at midnight;
     * an ISO week starts on the Monday at midnight.
     */
    public static long windowStart(Window window, long nowMillis) {
        java.time.LocalDate today = java.time.Instant.ofEpochMilli(nowMillis)
                .atZone(java.time.ZoneOffset.UTC).toLocalDate();
        java.time.LocalDate start = window == Window.WEEK
                ? today.with(java.time.DayOfWeek.MONDAY)
                : today;
        return start.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    /** A per-period cap: {@code cap} of zero or less is unlimited; otherwise {@code counted} must be below it. */
    public static boolean underCap(long counted, int cap) {
        return cap <= 0 || counted < cap;
    }

    /** Event participation needs {@code minScore} points; zero or less turns the minimum off. */
    public static boolean meetsMinScore(int score, int minScore) {
        return minScore <= 0 || score >= minScore;
    }

    /** A completed clan quest. */
    public static Credit quest(Weights weights) {
        if (!weights.quests) {
            return Credit.NONE;
        }
        return new Credit(weights.questWeight, 1, 0, 0);
    }

    /** A clan that took part in an event; {@code won} marks the winning clan. */
    public static Credit event(Weights weights, boolean participated, boolean won) {
        if (!weights.events || !participated) {
            return Credit.NONE;
        }
        if (won) {
            return new Credit(weights.eventWin, 0, 1, 1);
        }
        return new Credit(weights.eventParticipation, 0, 1, 0);
    }
}
