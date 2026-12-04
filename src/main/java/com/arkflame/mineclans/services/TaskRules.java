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
