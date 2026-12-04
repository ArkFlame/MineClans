package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.arkflame.mineclans.claims.ClaimAlertRules;
import com.arkflame.mineclans.claims.ClaimAlertRules.Kind;

/**
 * Per-clan, per-kind cooldown slots for claim alerts. Pure: no Bukkit types, so it is tested on the host.
 *
 * <p>Every change to a clan's entry happens inside one {@link ConcurrentHashMap#compute} call on that clan's key, and
 * pruning removes a clan only through {@link ConcurrentHashMap#computeIfPresent} on the same key. So "check the slot
 * and record the send" and "drop a fully expired clan" can never interleave: a prune cannot delete a clan's array
 * while another thread is about to write a send into it, and a send cannot land in an array that was already dropped.
 */
final class ClaimAlertCooldowns {

    /** Marks a kind slot as never sent. Times are epoch millis, so this value can never be a real send. */
    static final long NEVER = Long.MIN_VALUE;

    private final Map<UUID, long[]> lastSent = new ConcurrentHashMap<>();
    private final int maxTrackedClans;

    ClaimAlertCooldowns() {
        this(ClaimAlertRules.MAX_TRACKED_CLANS);
    }

    /** A small cap lets tests force pruning on every few clans. */
    ClaimAlertCooldowns(int maxTrackedClans) {
        this.maxTrackedClans = maxTrackedClans;
    }

    /** True when an alert of this kind may go out to the clan now. Does not record anything. */
    boolean isOpen(UUID clanId, Kind kind, long now, long cooldown) {
        long[] slots = lastSent.get(clanId);
        if (slots == null) {
            return true;
        }
        synchronized (slots) {
            return ClaimAlertRules.due(slots[kind.ordinal()] != NEVER, slots[kind.ordinal()], now, cooldown);
        }
    }

    /**
     * Claims the slot if it is due, recording {@code now} as the send time. Returns true only for the single caller
     * that wins the slot. Prunes fully expired clans first when the map is over its cap.
     */
    boolean tryClaim(UUID clanId, Kind kind, long now, long cooldown) {
        pruneExpiredClans(now, cooldown);
        boolean[] won = { false };
        int slot = kind.ordinal();
        lastSent.compute(clanId, (ignored, existing) -> {
            long[] slots = existing != null ? existing : freshSlots();
            synchronized (slots) {
                if (ClaimAlertRules.due(slots[slot] != NEVER, slots[slot], now, cooldown)) {
                    slots[slot] = now;
                    won[0] = true;
                }
            }
            return slots;
        });
        return won[0];
    }

    /** Number of clans currently tracked. For tests and the memory audit. */
    int trackedClans() {
        return lastSent.size();
    }

    /**
     * Drops clans whose every cooldown has passed once the map grows past the cap. Each candidate is re-checked and
     * removed inside its own {@code computeIfPresent}, so a concurrent send for that clan is either fully before or
     * fully after the removal.
     */
    private void pruneExpiredClans(long now, long cooldown) {
        if (lastSent.size() <= maxTrackedClans) {
            return;
        }
        List<UUID> candidates = new ArrayList<>(lastSent.keySet());
        for (UUID clanId : candidates) {
            lastSent.computeIfPresent(clanId, (ignored, slots) -> {
                synchronized (slots) {
                    return ClaimAlertRules.allSlotsDue(slots, NEVER, now, cooldown) ? null : slots;
                }
            });
        }
    }

    private static long[] freshSlots() {
        long[] fresh = new long[Kind.values().length];
        Arrays.fill(fresh, NEVER);
        return fresh;
    }
}
