package com.arkflame.mineclans.features;

import java.util.Locale;

import com.arkflame.mineclans.enums.RelationType;

/**
 * Pure decision table for /relations actions. Given the current state of two clans it says what
 * should happen; {@link RelationsFeature} applies the side effects (request storage, saves, war hooks).
 */
final class RelationTransitions {
    enum Kind {
        MISSING, SAME, NO_REQUEST, DENIED, LIMIT_ALLY, ACCEPTED, ALREADY, LIMIT_ENEMY, SET_ENEMY, SET_NEUTRAL, REQUESTED
    }

    /** Result of one action. {@code type} is set for ACCEPTED, SET_*, REQUESTED and LIMIT_ALLY. */
    static final class Outcome {
        final Kind kind;
        final RelationType type;
        /** True when the pending request between the two clans must be removed before anything else. */
        final boolean clearRequest;

        Outcome(Kind kind, RelationType type, boolean clearRequest) {
            this.kind = kind;
            this.type = type;
            this.clearRequest = clearRequest;
        }
    }

    private RelationTransitions() {
    }

    /** Lower-cases a typed keyword so {@code ALLY} and {@code Accept} match like {@code ally} and {@code accept}. */
    private static String keyword(String action) {
        return action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
    }

    static boolean isKnown(String action) {
        switch (keyword(action)) {
            case "ally":
            case "truce":
            case "enemy":
            case "neutral":
            case "accept":
            case "deny":
                return true;
            default:
                return false;
        }
    }

    /** The relation an action asks for; null for accept/deny (and for unknown actions). */
    static RelationType requestedType(String action) {
        switch (keyword(action)) {
            case "ally":
                return RelationType.ALLY;
            case "truce":
                return RelationType.TRUCE;
            case "enemy":
                return RelationType.ENEMY;
            case "neutral":
                return RelationType.NEUTRAL;
            default:
                return null;
        }
    }

    /**
     * @param action lower-case action, already checked with {@link #isKnown(String)}
     * @param otherMissing the target clan does not exist
     * @param sameFaction the target clan is the actor's own clan
     * @param pending relation type of the request between the clans, or null when there is none
     * @param current the actor's current relation with the target, or null
     * @param canAddAlly the actor may take another ally slot
     * @param canAddEnemy the actor may take another enemy slot
     */
    static Outcome decide(String action, boolean otherMissing, boolean sameFaction, RelationType pending,
            RelationType current, boolean canAddAlly, boolean canAddEnemy) {
        if (otherMissing) {
            return new Outcome(Kind.MISSING, null, false);
        }
        if (sameFaction) {
            return new Outcome(Kind.SAME, null, false);
        }
        String normalized = action.toLowerCase(Locale.ROOT);
        if ("accept".equals(normalized) || "deny".equals(normalized)) {
            if (pending == null) {
                return new Outcome(Kind.NO_REQUEST, null, false);
            }
            if ("deny".equals(normalized)) {
                return new Outcome(Kind.DENIED, null, true);
            }
            if (pending == RelationType.ALLY && !canAddAlly) {
                return new Outcome(Kind.LIMIT_ALLY, null, true);
            }
            return new Outcome(Kind.ACCEPTED, pending, true);
        }
        RelationType requested = requestedType(normalized);
        if (pending != null && pending == requested) {
            if (requested == RelationType.ALLY && !canAddAlly) {
                return new Outcome(Kind.LIMIT_ALLY, null, true);
            }
            return new Outcome(Kind.ACCEPTED, requested, true);
        }
        if (current != null && current == requested) {
            return new Outcome(Kind.ALREADY, null, false);
        }
        if (requested == RelationType.ENEMY) {
            if (!canAddEnemy) {
                return new Outcome(Kind.LIMIT_ENEMY, null, false);
            }
            // A direct change supersedes any standing request, so it cannot be accepted later.
            return new Outcome(Kind.SET_ENEMY, RelationType.ENEMY, pending != null);
        }
        if (requested == RelationType.NEUTRAL) {
            return new Outcome(Kind.SET_NEUTRAL, RelationType.NEUTRAL, pending != null);
        }
        if (requested == RelationType.ALLY && !canAddAlly) {
            return new Outcome(Kind.LIMIT_ALLY, null, false);
        }
        return new Outcome(Kind.REQUESTED, requested, false);
    }
}
