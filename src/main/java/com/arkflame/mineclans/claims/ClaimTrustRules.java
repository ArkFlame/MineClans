package com.arkflame.mineclans.claims;

/**
 * Pure decisions for {@code /f trust <player>}: who may be trusted into a clan's claims and how many. Callers read
 * membership, relations and the stored list, then pass the answers in, so every refusal is testable without a server.
 */
public final class ClaimTrustRules {

    /** Hard ceiling on the configured per-clan limit, so a typo cannot store an unbounded list. */
    public static final int MAX_TRUSTED_CEILING = 500;

    /** Result of a trust add. Only {@link #ADDED} changes stored state. */
    public enum AddResult {
        ADDED,
        /** The target is the moderator who ran the command. */
        SELF,
        /** The target already belongs to the clan, so trust would do nothing. */
        MEMBER,
        /** The clan and the target's clan are enemies in either direction; enemies are never trusted. */
        ENEMY,
        ALREADY_TRUSTED,
        LIMIT_REACHED
    }

    private ClaimTrustRules() {
    }

    /** Names shown per page of {@code /f trusted}, so a long list never floods chat. */
    public static final int PAGE_SIZE = 8;

    /** Number of pages for a list of {@code total} names. An empty list still has one (empty) page. */
    public static int pageCount(int total) {
        return Math.max(1, (Math.max(0, total) + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** The 1-based page actually shown: the request clamped into 1 through {@link #pageCount}. Bad input means page 1. */
    public static int shownPage(int requested, int total) {
        return Math.max(1, Math.min(requested, pageCount(total)));
    }

    /** First index (inclusive) of a 1-based page in the full list. */
    public static int pageStart(int page) {
        return (Math.max(1, page) - 1) * PAGE_SIZE;
    }

    /** End index (exclusive) of a 1-based page in a list of {@code total} names. */
    public static int pageEnd(int page, int total) {
        return Math.min(Math.max(0, total), pageStart(page) + PAGE_SIZE);
    }

    /** Clamps the configured per-clan limit to 1 through {@link #MAX_TRUSTED_CEILING}. Non-positive values mean 1. */
    public static int sanitizedMax(int configured) {
        return Math.max(1, Math.min(MAX_TRUSTED_CEILING, configured));
    }

    /**
     * Checks in this order; the first failing check wins.
     *
     * @param targetIsSelf the target is the acting player
     * @param targetIsMember the target is already a member of the clan
     * @param targetIsEnemy the clan is an enemy of the target's clan, in either direction
     * @param alreadyTrusted the target is already on the clan's trust list
     * @param trustedCount how many players the clan already trusts
     * @param max the configured limit (pass the value through {@link #sanitizedMax} first)
     */
    public static AddResult decideAdd(boolean targetIsSelf, boolean targetIsMember, boolean targetIsEnemy,
            boolean alreadyTrusted, int trustedCount, int max) {
        if (targetIsSelf) {
            return AddResult.SELF;
        }
        if (targetIsMember) {
            return AddResult.MEMBER;
        }
        if (targetIsEnemy) {
            return AddResult.ENEMY;
        }
        if (alreadyTrusted) {
            return AddResult.ALREADY_TRUSTED;
        }
        if (trustedCount >= sanitizedMax(max)) {
            return AddResult.LIMIT_REACHED;
        }
        return AddResult.ADDED;
    }
}
