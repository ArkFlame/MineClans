package com.arkflame.mineclans.services;

/**
 * Pure perk decisions: expiry arithmetic, ownership, affordability and the
 * purchase retry gate. No Bukkit, no database, no clock reads, so they are
 * unit-testable.
 */
public final class PerkRules {
    private PerkRules() {
    }

    /**
     * New expiry after a purchase. Buying again extends from the current expiry
     * when it is still running, and from now when it has lapsed.
     */
    public static long expiryAfterPurchase(long now, Long currentExpiry, long durationMillis) {
        long base = Math.max(now, currentExpiry == null ? 0L : currentExpiry);
        return base + durationMillis;
    }

    /** A perk is owned only while its expiry is strictly in the future. */
    public static boolean isOwned(Long expiry, long now) {
        return expiry != null && expiry > now;
    }

    /** Remaining minutes rounded up; 0 when not owned or lapsed. */
    public static long remainingMinutes(Long expiry, long now) {
        long left = expiry == null ? 0 : expiry - now;
        return left <= 0 ? 0 : (left + 59_999L) / 60_000L;
    }

    public static boolean canAfford(double balance, double price) {
        return balance >= price;
    }

    /**
     * Whether a purchase should run again after a load finished. A failed load
     * must not re-enter the purchase, or every retry triggers another load.
     */
    public static boolean retryPurchaseAfterLoad(boolean loadSucceeded) {
        return loadSucceeded;
    }
}
