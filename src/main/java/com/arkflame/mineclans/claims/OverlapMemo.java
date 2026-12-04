package com.arkflame.mineclans.claims;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Remembers WorldGuard overlap answers per chunk so they can be resolved on the thread that owns the region and
 * then read later on another thread (the database lane) without touching WorldGuard again.
 *
 * <p>{@link #overlaps} asks the source once per cell and records the answer. {@link #failClosed} answers from the
 * record only: a cell that was never resolved counts as overlapping, so a plan can never claim a chunk whose
 * WorldGuard state was not checked. Not thread-safe; use it on one thread for resolving, then hand over a fresh
 * {@link #failClosed} predicate which reads an unmodifiable snapshot.
 */
public final class OverlapMemo {
    private final Predicate<ClaimFillRules.Cell> source;
    private final Map<ClaimFillRules.Cell, Boolean> answers = new HashMap<>();

    public OverlapMemo(Predicate<ClaimFillRules.Cell> source) {
        this.source = source;
    }

    /** Asks the source once for this cell and remembers the answer. */
    public boolean overlaps(ClaimFillRules.Cell cell) {
        Boolean known = answers.get(cell);
        if (known == null) {
            known = source.test(cell);
            answers.put(cell, known);
        }
        return known;
    }

    /**
     * A predicate over the recorded answers only. Unknown cells return true (fail closed). It does not call the
     * source, so it is safe to use on any thread once resolving is finished.
     */
    public Predicate<ClaimFillRules.Cell> failClosed() {
        final Map<ClaimFillRules.Cell, Boolean> snapshot = new HashMap<>(answers);
        return cell -> {
            Boolean known = snapshot.get(cell);
            return known == null || known;
        };
    }
}
