package com.arkflame.mineclans.claims;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure planning for {@code /f claim fill}: the unclaimed region enclosed around the player's chunk.
 *
 * <p>A breadth-first flood starts at the player's chunk and walks the four orthogonal neighbours that are free to
 * claim. Chunks owned by any clan, or otherwise not claimable, are walls. A region that escapes the cap is open
 * ground, so it is refused as {@link Outcome#UNBOUNDED} instead of being claimed piecemeal. The flood stops as soon as
 * it passes the cap, so an open plain costs at most {@code maxChunks + 1} visits.
 */
public final class ClaimFillRules {

    /** Whether a chunk may be claimed by the acting clan: unclaimed and not blocked by another rule. */
    public interface FreeChunks {
        boolean isFree(int x, int z);
    }

    /** Outcome of the plan. Only {@link #OK} carries chunks to claim. */
    public enum Outcome {
        OK,
        /** The player's own chunk is not free (already claimed, or blocked). */
        START_NOT_FREE,
        /** The free region reaches past the configured cap, so it is open ground or too large. */
        UNBOUNDED,
        /** Claiming the whole region would exceed the clan's chunk limit. */
        LIMIT_REACHED,
        /** Command-level: a chunk was refused by the normal claim rules during validation, nothing was taken. */
        BLOCKED,
        /** Command-level: a claim was refused midway, so the chunks already taken were released again. */
        ROLLED_BACK
    }

    /** A chunk coordinate. */
    public static final class Cell {
        public final int x;
        public final int z;

        public Cell(int x, int z) {
            this.x = x;
            this.z = z;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Cell)) {
                return false;
            }
            Cell cell = (Cell) other;
            return x == cell.x && z == cell.z;
        }

        @Override
        public int hashCode() {
            return 31 * x + z;
        }

        @Override
        public String toString() {
            return x + "," + z;
        }
    }

    /** The plan: the outcome and, when OK, every chunk of the enclosed region (start chunk included). */
    public static final class Plan {
        public final Outcome outcome;
        public final List<Cell> cells;
        /** Size of the enclosed region that was measured (0 when the start chunk was not free). */
        public final int regionSize;

        Plan(Outcome outcome, List<Cell> cells, int regionSize) {
            this.outcome = outcome;
            this.cells = cells;
            this.regionSize = regionSize;
        }
    }

    private ClaimFillRules() {
    }

    /**
     * Plans the fill. Checks run in this order: the start chunk must be free, the enclosed region must fit under
     * {@code maxChunks}, and {@code claimed + region} must not exceed {@code limit}.
     *
     * @param startX chunk x of the player
     * @param startZ chunk z of the player
     * @param maxChunks the cap on region size (already clamped to at least 1 by the caller)
     * @param claimed chunks the clan already holds
     * @param limit the clan's chunk limit
     * @param free answers whether a chunk is free to claim
     */
    public static Plan plan(int startX, int startZ, int maxChunks, int claimed, int limit, FreeChunks free) {
        if (!free.isFree(startX, startZ)) {
            return new Plan(Outcome.START_NOT_FREE, Collections.<Cell>emptyList(), 0);
        }
        int cap = Math.max(1, maxChunks);
        Set<Cell> seen = new HashSet<>();
        List<Cell> region = new ArrayList<>();
        Deque<Cell> queue = new ArrayDeque<>();
        Cell start = new Cell(startX, startZ);
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Cell cell = queue.poll();
            region.add(cell);
            if (region.size() > cap) {
                return new Plan(Outcome.UNBOUNDED, Collections.<Cell>emptyList(), region.size());
            }
            for (Cell next : neighbours(cell)) {
                if (!seen.contains(next) && free.isFree(next.x, next.z)) {
                    seen.add(next);
                    queue.add(next);
                }
            }
        }
        if (claimed + region.size() > limit) {
            return new Plan(Outcome.LIMIT_REACHED, Collections.<Cell>emptyList(), region.size());
        }
        return new Plan(Outcome.OK, region, region.size());
    }

    private static Cell[] neighbours(Cell cell) {
        return new Cell[] {
            new Cell(cell.x + 1, cell.z), new Cell(cell.x - 1, cell.z),
            new Cell(cell.x, cell.z + 1), new Cell(cell.x, cell.z - 1)
        };
    }
}
