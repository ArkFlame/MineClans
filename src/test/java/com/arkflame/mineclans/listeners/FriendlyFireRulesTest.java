package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;

/** Friendly-fire matrix by relation: clan friendly fire flag, relations config, and the no-service fallback. */
public class FriendlyFireRulesTest {

    @Test
    public void sameClanFollowsTheAttackersFriendlyFireFlag() {
        assertTrue(FriendlyFireRules.hitAllowed(RelationType.SAME_FACTION, true, relation -> false));
        assertFalse(FriendlyFireRules.hitAllowed(RelationType.SAME_FACTION, false, relation -> true));
    }

    @Test
    public void otherRelationsFollowTheRelationsRule() {
        RelationType[] others = {RelationType.ALLY, RelationType.TRUCE, RelationType.NEUTRAL, RelationType.ENEMY};
        for (RelationType relation : others) {
            assertTrue(relation.name(), FriendlyFireRules.hitAllowed(relation, false, r -> true));
            assertFalse(relation.name(), FriendlyFireRules.hitAllowed(relation, true, r -> false));
        }
    }

    @Test
    public void sameClanIgnoresTheRelationsRule() {
        assertFalse(FriendlyFireRules.hitAllowed(RelationType.SAME_FACTION, false, r -> true));
    }

    @Test
    public void missingRelationsServiceAllowsTheHit() {
        assertTrue(FriendlyFireRules.hitAllowed(RelationType.ENEMY, false, null));
        assertTrue(FriendlyFireRules.hitAllowed(RelationType.ALLY, false, null));
    }

    @Test
    public void relationsRuleCanAllowEnemyHitsSelectively() {
        assertTrue(FriendlyFireRules.hitAllowed(RelationType.ENEMY, false, r -> r == RelationType.ENEMY));
        assertFalse(FriendlyFireRules.hitAllowed(RelationType.ALLY, false, r -> r == RelationType.ENEMY));
    }
}
