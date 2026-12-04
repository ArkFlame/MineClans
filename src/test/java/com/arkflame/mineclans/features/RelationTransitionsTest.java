package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.features.RelationTransitions.Kind;
import com.arkflame.mineclans.features.RelationTransitions.Outcome;

/** Characterizes the /relations decision table that used to live inline in RelationsFeature.act. */
public class RelationTransitionsTest {

    @Test
    public void relationKeywordsAreMatchedWhateverTheCase() {
        assertTrue(RelationTransitions.isKnown("ALLY"));
        assertTrue(RelationTransitions.isKnown("Accept"));
        assertTrue(RelationTransitions.isKnown("DENY"));
        assertFalse(RelationTransitions.isKnown(null));
        assertFalse(RelationTransitions.isKnown("friend"));
    }

    @Test
    public void requestedRelationIsMatchedWhateverTheCase() {
        assertEquals(RelationType.TRUCE, RelationTransitions.requestedType("Truce"));
        assertEquals(RelationType.ENEMY, RelationTransitions.requestedType("ENEMY"));
        assertNull(RelationTransitions.requestedType("Accept"));
        assertNull(RelationTransitions.requestedType(null));
    }

    private static Outcome run(String action, boolean missing, boolean same, RelationType pending,
            RelationType current, boolean canAlly, boolean canEnemy) {
        return RelationTransitions.decide(action, missing, same, pending, current, canAlly, canEnemy);
    }

    @Test
    public void missingAndSameFactionStopFirst() {
        assertEquals(Kind.MISSING, run("ally", true, false, RelationType.ALLY, null, true, true).kind);
        assertEquals(Kind.SAME, run("accept", false, true, RelationType.ALLY, null, true, true).kind);
        assertFalse(run("deny", false, true, RelationType.ALLY, null, true, true).clearRequest);
    }

    @Test
    public void acceptWithoutRequestChangesNothing() {
        Outcome outcome = run("accept", false, false, null, null, true, true);
        assertEquals(Kind.NO_REQUEST, outcome.kind);
        assertFalse(outcome.clearRequest);
    }

    @Test
    public void denyClearsTheRequestAndReportsDenied() {
        Outcome outcome = run("deny", false, false, RelationType.TRUCE, null, true, true);
        assertEquals(Kind.DENIED, outcome.kind);
        assertTrue(outcome.clearRequest);
    }

    @Test
    public void acceptingAPendingAllyNeedsARoomySlot() {
        Outcome full = run("accept", false, false, RelationType.ALLY, null, false, true);
        assertEquals(Kind.LIMIT_ALLY, full.kind);
        assertTrue("request is cleared even when the limit stops the accept", full.clearRequest);

        Outcome ok = run("accept", false, false, RelationType.ALLY, null, true, true);
        assertEquals(Kind.ACCEPTED, ok.kind);
        assertEquals(RelationType.ALLY, ok.type);
        assertTrue(ok.clearRequest);
    }

    @Test
    public void acceptingAPendingTruceIgnoresAllySlots() {
        Outcome outcome = run("accept", false, false, RelationType.TRUCE, null, false, false);
        assertEquals(Kind.ACCEPTED, outcome.kind);
        assertEquals(RelationType.TRUCE, outcome.type);
    }

    @Test
    public void matchingPendingRequestIsAcceptedByTheSameAction() {
        Outcome outcome = run("ally", false, false, RelationType.ALLY, null, true, true);
        assertEquals(Kind.ACCEPTED, outcome.kind);
        assertEquals(RelationType.ALLY, outcome.type);
        assertTrue(outcome.clearRequest);

        Outcome full = run("ally", false, false, RelationType.ALLY, null, false, true);
        assertEquals(Kind.LIMIT_ALLY, full.kind);
        assertTrue(full.clearRequest);
    }

    @Test
    public void mismatchedPendingDoesNotAccept() {
        Outcome outcome = run("truce", false, false, RelationType.ALLY, null, true, true);
        assertEquals(Kind.REQUESTED, outcome.kind);
        assertEquals(RelationType.TRUCE, outcome.type);
        assertFalse(outcome.clearRequest);
    }

    @Test
    public void alreadyHoldingTheRelationWinsOverRequesting() {
        assertEquals(Kind.ALREADY, run("enemy", false, false, null, RelationType.ENEMY, true, true).kind);
        assertEquals(Kind.ALREADY, run("truce", false, false, null, RelationType.TRUCE, true, true).kind);
    }

    @Test
    public void enemyIsSetDirectlyOrRefusedAtTheLimit() {
        Outcome set = run("enemy", false, false, null, null, true, true);
        assertEquals(Kind.SET_ENEMY, set.kind);
        assertEquals(RelationType.ENEMY, set.type);
        assertEquals(Kind.LIMIT_ENEMY, run("enemy", false, false, null, null, true, false).kind);
    }

    @Test
    public void neutralIsAlwaysSetDirectly() {
        Outcome outcome = run("neutral", false, false, null, RelationType.ALLY, false, false);
        assertEquals(Kind.SET_NEUTRAL, outcome.kind);
        assertEquals(RelationType.NEUTRAL, outcome.type);
        assertFalse(outcome.clearRequest);
    }

    @Test
    public void newAllyRequestNeedsARoomySlotButNoClear() {
        Outcome full = run("ally", false, false, null, null, false, true);
        assertEquals(Kind.LIMIT_ALLY, full.kind);
        assertFalse(full.clearRequest);

        Outcome ok = run("ally", false, false, null, null, true, true);
        assertEquals(Kind.REQUESTED, ok.kind);
        assertEquals(RelationType.ALLY, ok.type);
    }

    /**
     * Regression: declaring enemy or neutral unilaterally left a pending ally or truce request from the other
     * clan in storage. A later "accept" then turned the new enemy into an ally via applyMutual. A standing
     * request between the pair must be cleared by any direct relation change.
     */
    @Test
    public void declaredEnemyClearsAStandingRequestBetweenTheClans() {
        Outcome enemy = run("enemy", false, false, RelationType.ALLY, null, true, true);
        assertEquals(Kind.SET_ENEMY, enemy.kind);
        assertTrue("pending request must be cleared when enemy is declared", enemy.clearRequest);
    }

    @Test
    public void declaredNeutralClearsAStandingRequestBetweenTheClans() {
        Outcome neutral = run("neutral", false, false, RelationType.TRUCE, RelationType.ENEMY, true, true);
        assertEquals(Kind.SET_NEUTRAL, neutral.kind);
        assertTrue("pending request must be cleared when neutral is set", neutral.clearRequest);
    }

    @Test
    public void unilateralChangesWithoutARequestClearNothing() {
        assertFalse(run("enemy", false, false, null, null, true, true).clearRequest);
        assertFalse(run("neutral", false, false, null, null, true, true).clearRequest);
    }

    @Test
    public void actionNamesAndTypes() {
        assertTrue(RelationTransitions.isKnown("ally"));
        assertTrue(RelationTransitions.isKnown("accept"));
        assertFalse(RelationTransitions.isKnown("usage"));
        assertFalse(RelationTransitions.isKnown(""));
        assertEquals(RelationType.TRUCE, RelationTransitions.requestedType("truce"));
        assertNull(RelationTransitions.requestedType("accept"));
    }
}
