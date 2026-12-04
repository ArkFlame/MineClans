package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimFillRules.Cell;
import com.arkflame.mineclans.claims.ClaimFillRules.Outcome;

public class ClaimFillRulesTest {

    /** Walls are the chunks other clans hold; everything else is free. */
    private static ClaimFillRules.FreeChunks freeExcept(final Set<Cell> walls) {
        return (x, z) -> !walls.contains(new Cell(x, z));
    }

    /** A square ring of walls with side {@code size}, centred on the origin, leaving the interior free. */
    private static Set<Cell> ring(int radius) {
        Set<Cell> walls = new HashSet<>();
        for (int i = -radius; i <= radius; i++) {
            walls.add(new Cell(i, -radius));
            walls.add(new Cell(i, radius));
            walls.add(new Cell(-radius, i));
            walls.add(new Cell(radius, i));
        }
        return walls;
    }

    @Test
    public void enclosedRegionIsClaimedWhole() {
        // Interior of a ring with radius 2 is 3x3 = 9 chunks (the walls are at +-2).
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(ring(2)));
        assertEquals(Outcome.OK, plan.outcome);
        assertEquals(9, plan.cells.size());
        assertTrue(plan.cells.contains(new Cell(0, 0)));
        assertTrue(plan.cells.contains(new Cell(1, -1)));
    }

    @Test
    public void openRegionIsRefusedAsUnbounded() {
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(new HashSet<Cell>()));
        assertEquals(Outcome.UNBOUNDED, plan.outcome);
        assertTrue(plan.cells.isEmpty());
    }

    @Test
    public void regionLargerThanCapIsRefused() {
        // Radius 5 ring: interior 9x9 = 81 chunks, above a cap of 25.
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 200, freeExcept(ring(5)));
        assertEquals(Outcome.UNBOUNDED, plan.outcome);
    }

    @Test
    public void regionExactlyAtCapIsAccepted() {
        // Radius 3 ring: interior 5x5 = 25 chunks, exactly the cap.
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(ring(3)));
        assertEquals(Outcome.OK, plan.outcome);
        assertEquals(25, plan.cells.size());
    }

    @Test
    public void limitIsCountedAgainstAlreadyClaimedChunks() {
        // 9 free chunks, 32 already held, limit 40: 32 + 9 = 41 is over the limit.
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 32, 40, freeExcept(ring(2)));
        assertEquals(Outcome.LIMIT_REACHED, plan.outcome);
        // 31 held: 31 + 9 = 40 fits exactly.
        assertEquals(Outcome.OK, ClaimFillRules.plan(0, 0, 25, 31, 40, freeExcept(ring(2))).outcome);
    }

    @Test
    public void startChunkThatIsNotFreeIsRefused() {
        Set<Cell> walls = ring(2);
        walls.add(new Cell(0, 0));
        assertEquals(Outcome.START_NOT_FREE, ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(walls)).outcome);
    }

    @Test
    public void foreignClaimInsideRegionActsAsBoundary() {
        // A foreign column at x = 1 splits the radius-2 ring: the flood from (0, 0) gets the left half only,
        // x in {-1, 0} by z in {-1, 0, 1}, which is 6 chunks and is enclosed.
        Set<Cell> walls = ring(2);
        walls.add(new Cell(1, 0));
        walls.add(new Cell(1, 1));
        walls.add(new Cell(1, -1));
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(walls));
        assertEquals(Outcome.OK, plan.outcome);
        assertEquals(6, plan.cells.size());
        assertTrue(!plan.cells.contains(new Cell(1, 0)));
        assertTrue(!plan.cells.contains(new Cell(2, 0)));
    }

    @Test
    public void diagonalGapDoesNotLeakOut() {
        // The ring's corner (2,2) is open. It touches the interior only diagonally from (1,1), so a 4-connected
        // flood stays inside the 3x3 interior and does not reach the open corner.
        Set<Cell> walls = ring(2);
        walls.remove(new Cell(2, 2));
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(walls));
        assertEquals(Outcome.OK, plan.outcome);
        assertEquals(9, plan.cells.size());
        assertTrue(!plan.cells.contains(new Cell(2, 2)));
    }

    @Test
    public void singleFreeChunkEnclosedOnFourSidesIsOk() {
        Set<Cell> walls = new HashSet<>();
        walls.add(new Cell(1, 0));
        walls.add(new Cell(-1, 0));
        walls.add(new Cell(0, 1));
        walls.add(new Cell(0, -1));
        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 25, 0, 40, freeExcept(walls));
        assertEquals(Outcome.OK, plan.outcome);
        assertEquals(1, plan.cells.size());
    }

    @Test
    public void capOfOneRefusesTwoChunkPocket() {
        Set<Cell> walls = new HashSet<>();
        walls.add(new Cell(-1, 0));
        walls.add(new Cell(0, 1));
        walls.add(new Cell(0, -1));
        walls.add(new Cell(2, 0));
        walls.add(new Cell(1, 1));
        walls.add(new Cell(1, -1));
        // Pocket is (0,0) and (1,0): two chunks, cap 1 refuses.
        assertEquals(Outcome.UNBOUNDED, ClaimFillRules.plan(0, 0, 1, 0, 40, freeExcept(walls)).outcome);
    }
}
