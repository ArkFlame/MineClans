package com.arkflame.mineclans.listeners;

import java.util.function.Predicate;

import com.arkflame.mineclans.enums.RelationType;

/** Pure friendly-fire decision behind {@link FactionFriendlyFireListener}. No server or relations service needed. */
final class FriendlyFireRules {

    private FriendlyFireRules() {
    }

    /**
     * @param relation the effective relation between the attacker's and the victim's clan
     * @param sameFactionFriendlyFire the attacker's clan has friendly fire switched on (used for SAME_FACTION only)
     * @param relationRule the relations config rule for a non-clan relation, or null when no relations service is
     *                     loaded (then the hit is allowed, as before)
     * @return true when the hit may land
     */
    static boolean hitAllowed(RelationType relation, boolean sameFactionFriendlyFire,
            Predicate<RelationType> relationRule) {
        if (relation == RelationType.SAME_FACTION) {
            return sameFactionFriendlyFire;
        }
        return relationRule == null || relationRule.test(relation);
    }
}
