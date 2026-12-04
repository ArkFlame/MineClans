package com.arkflame.mineclans.claims;

import java.util.UUID;

/**
 * Pure rules for claim alerts: who an alert is about, how often a clan hears about one kind again, and who in the
 * clan receives it. No Bukkit types here, so the rules are tested on the host.
 */
public final class ClaimAlertRules {

    /** Two things that can happen to a clan's land and are worth telling its online members about. */
    public enum Kind {
        /** An outsider was stopped from building, breaking or using blocks in a claim. */
        RAID,
        /** An enemy or clanless player walked into a claimed chunk. */
        INTRUSION
    }

    /** Longest cooldown accepted from claim-alerts.yml, in seconds (one hour). */
    public static final int MAX_COOLDOWN_SECONDS = 3600;

    /**
     * Clans whose cooldown slots are kept before fully expired entries are dropped. An expired entry behaves exactly
     * like a missing one, so dropping it never changes whether an alert goes out.
     */
    public static final int MAX_TRACKED_CLANS = 1024;

    private ClaimAlertRules() {
    }

    /** Converts the configured cooldown to milliseconds, clamped to 0 through {@link #MAX_COOLDOWN_SECONDS}. */
    public static long cooldownMillis(int configuredSeconds) {
        int clamped = Math.max(0, Math.min(MAX_COOLDOWN_SECONDS, configuredSeconds));
        return clamped * 1000L;
    }

    /**
     * True when no alert of this kind went out to the clan yet, or the cooldown has passed. A last-sent time in the
     * future (the clock moved back) counts as passed so alerts never stop for good.
     */
    public static boolean shouldSend(Long lastSentMillis, long nowMillis, long cooldownMillis) {
        return due(lastSentMillis != null, lastSentMillis == null ? 0L : lastSentMillis, nowMillis, cooldownMillis);
    }

    /**
     * Primitive form of {@link #shouldSend}, used on the event path so no {@code Long} is boxed. {@code hasLast} false
     * means nothing was sent yet.
     */
    public static boolean due(boolean hasLast, long lastSentMillis, long nowMillis, long cooldownMillis) {
        if (!hasLast) {
            return true;
        }
        long elapsed = nowMillis - lastSentMillis;
        return elapsed < 0 || elapsed >= cooldownMillis;
    }

    /**
     * True when every cooldown slot of one clan is due at {@code nowMillis}. A slot holding {@code neverMarker} was never
     * sent and counts as due. Used to decide whether a clan's entry can be dropped from the cooldown map.
     */
    public static boolean allSlotsDue(long[] slots, long neverMarker, long nowMillis, long cooldownMillis) {
        for (long slot : slots) {
            if (slot != neverMarker && !due(true, slot, nowMillis, cooldownMillis)) {
                return false;
            }
        }
        return true;
    }

    /**
     * An intrusion is an outsider walking in: the chunk has an owner and the walker is not on the owner's team.
     * Same-team players, and walkers into wilderness, never alert.
     */
    public static boolean isIntrusion(boolean sameTeam, UUID clanId) {
        return clanId != null && !sameTeam;
    }

    /** Whether a member gets the alert: everyone, or only moderators and above when {@code moderatorsOnly} is set. */
    public static boolean isRecipient(boolean moderatorOrAbove, boolean moderatorsOnly) {
        return !moderatorsOnly || moderatorOrAbove;
    }

    /** Cooldown slot for one clan and one kind, so a raid alert never silences an intrusion alert. */
    public static String cooldownKey(Kind kind, UUID clanId) {
        return kind.name() + ':' + clanId;
    }
}
