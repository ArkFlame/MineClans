package com.arkflame.mineclans.api;

/**
 * Pure combat bookkeeping rules behind {@link ClanCombatOps}. Plain values in, decision out, so the kill-farming
 * guards and the death power rule can be tested without a server.
 */
final class ClanCombatRules {

    private ClanCombatRules() {
    }

    /**
     * A kill counts toward the war scoreboard only when the victim's clan is an enemy and the killer's clan records
     * the victim as a new kill. Per-player dedupe alone is not enough: a rotating member could otherwise farm war
     * kills on the same enemy player that the clan kill tally already rejected.
     *
     * @param enemy the killer's clan has declared the victim's clan an enemy
     * @param factionNewKill the killer's clan had not counted this victim before
     */
    static boolean isWarKill(boolean enemy, boolean factionNewKill) {
        return enemy && factionNewKill;
    }

    /**
     * A death costs power only when the configured loss is positive; the member's clan total must then be
     * recomputed, or the clan keeps showing the pre-death power.
     */
    static boolean powerLossRefreshesFaction(double powerLoss, boolean hasFaction) {
        return powerLoss > 0 && hasFaction;
    }
}
