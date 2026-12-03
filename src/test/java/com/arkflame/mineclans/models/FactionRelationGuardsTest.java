package com.arkflame.mineclans.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Collections;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;

public class FactionRelationGuardsTest {

    private static Faction faction(String name) {
        return new Faction(UUID.randomUUID(), UUID.randomUUID(), name, name);
    }

    @Test
    public void selfRelationIsNeverStoredEvenFromRawRows() {
        Faction alpha = faction("alpha");
        UUID id = alpha.getId();
        alpha.setRelation(id, new Relation(id, id, "ENEMY"));
        assertEquals(RelationType.SAME_FACTION, alpha.getRelationType(id));
        assertEquals(0, alpha.getRelations().size());

        alpha.setRelations(Collections.singleton(new Relation(id, id, "ALLY")));
        assertEquals(RelationType.SAME_FACTION, alpha.getRelationType(id));
        assertEquals(0, alpha.getRelations().size());
    }

    @Test
    public void nullRelationTargetIsIgnoredInsteadOfThrowing() {
        Faction alpha = faction("alpha");
        alpha.setRelation(null, new Relation(alpha.getId(), null, "ENEMY"));
        assertEquals(0, alpha.getRelations().size());
    }

    @Test
    public void relationStaysOneSidedUntilTheOtherClanStoresItsOwn() {
        Faction alpha = faction("alpha");
        Faction beta = faction("beta");
        alpha.setRelation(beta.getId(), new Relation(alpha.getId(), beta.getId(), "ENEMY"));
        assertEquals(RelationType.ENEMY, alpha.getRelationType(beta));
        assertEquals(RelationType.NEUTRAL, beta.getRelationType(alpha));
    }

    @Test
    public void nonFiniteOrNegativeBalancesAreRejected() {
        Faction alpha = faction("alpha");
        alpha.setBalance(25.5);
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.01}) {
            alpha.setBalance(bad);
            assertEquals(25.5, alpha.getBalance(), 0);
        }
        alpha.setBalance(0);
        assertEquals(0, alpha.getBalance(), 0);
    }

    @Test
    public void disbandIsIdempotentAndClearsEconomyAndRelations() {
        Faction alpha = faction("alpha");
        Faction beta = faction("beta");
        alpha.setBalance(500);
        alpha.setRelation(beta.getId(), new Relation(alpha.getId(), beta.getId(), "ALLY"));
        alpha.disbandFaction();
        alpha.disbandFaction();
        assertEquals(0, alpha.getBalance(), 0);
        assertEquals(0, alpha.getRelations().size());
        assertEquals(RelationType.NEUTRAL, alpha.getRelationType(beta));
    }

    @Test
    public void nullDisplayNameIsRejectedAsInvalidNotAsNullPointer() {
        Faction alpha = faction("alpha");
        assertThrows(IllegalArgumentException.class, () -> alpha.setDisplayName(null));
    }

    @Test
    public void nullOtherFactionIsNeutral() {
        Faction alpha = faction("alpha");
        assertEquals(RelationType.NEUTRAL, alpha.getRelationType((Faction) null));
    }
}
