package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimFillRules.Cell;

/** A fake WorldGuard: the "regions" are a set of cells; every call is counted. */
public class OverlapMemoTest {

    private static Predicate<Cell> fakeHook(final Set<Cell> regions, final AtomicInteger calls) {
        return cell -> {
            calls.incrementAndGet();
            return regions.contains(cell);
        };
    }

    @Test
    public void asksTheHookOncePerCell() {
        Set<Cell> regions = new HashSet<>();
        regions.add(new Cell(2, 2));
        AtomicInteger calls = new AtomicInteger();
        OverlapMemo memo = new OverlapMemo(fakeHook(regions, calls));

        assertTrue(memo.overlaps(new Cell(2, 2)));
        assertTrue(memo.overlaps(new Cell(2, 2)));
        assertFalse(memo.overlaps(new Cell(0, 0)));
        assertFalse(memo.overlaps(new Cell(0, 0)));
        assertEquals(2, calls.get());
    }

    @Test
    public void failClosedReturnsTheRecordedAnswers() {
        Set<Cell> regions = new HashSet<>();
        regions.add(new Cell(2, 2));
        AtomicInteger calls = new AtomicInteger();
        OverlapMemo memo = new OverlapMemo(fakeHook(regions, calls));
        memo.overlaps(new Cell(2, 2));
        memo.overlaps(new Cell(0, 0));
        int callsBefore = calls.get();

        Predicate<Cell> handedOver = memo.failClosed();

        assertTrue(handedOver.test(new Cell(2, 2)));
        assertFalse(handedOver.test(new Cell(0, 0)));
        assertEquals("the handed-over predicate never asks the hook", callsBefore, calls.get());
    }

    @Test
    public void unresolvedCellFailsClosed() {
        AtomicInteger calls = new AtomicInteger();
        OverlapMemo memo = new OverlapMemo(fakeHook(new HashSet<Cell>(), calls));
        memo.overlaps(new Cell(0, 0));

        Predicate<Cell> handedOver = memo.failClosed();

        assertTrue("a cell nobody resolved must count as overlapping", handedOver.test(new Cell(5, 5)));
        assertEquals(1, calls.get());
    }

    @Test
    public void planUsesResolvedAnswersAndSkipsOverlappingCells() {
        // A WorldGuard region sits on the chunk east of the start; the plan must not take it.
        Set<Cell> regions = new HashSet<>();
        regions.add(new Cell(1, 0));
        AtomicInteger calls = new AtomicInteger();
        final OverlapMemo memo = new OverlapMemo(fakeHook(regions, calls));

        ClaimFillRules.Plan plan = ClaimFillRules.plan(0, 0, 4, 0, 100,
                (x, z) -> memo.overlaps(new Cell(x, z)) == false);

        assertTrue(calls.get() > 0);
        assertFalse("the plan must not include the region chunk", plan.cells.contains(new Cell(1, 0)));
        Predicate<Cell> handedOver = memo.failClosed();
        assertTrue(handedOver.test(new Cell(1, 0)));
    }
}
