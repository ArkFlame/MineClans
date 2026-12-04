package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.arkflame.mineclans.enums.Rank;

/**
 * Pure rules for join requests to a closed clan. No Bukkit or database calls, so the order of the checks is tested
 * directly. The checks run in this order: already in a clan, open clan (use /f join), banned, already pending,
 * recently denied, full.
 *
 * <p>A stored request is {@code <epoch millis>|<name>}. A value without the separator is a request from before expiry
 * existed: it has no time, so it is named and never expires.
 */
public final class JoinRequestRules {

    /** The outcome of asking to join. Only {@link #ALLOWED} stores a request. */
    public enum Decision {
        ALLOWED, ALREADY_IN_CLAN, CLAN_OPEN, BANNED, ALREADY_PENDING, DENIED_RECENTLY, FULL
    }

    static final char SEPARATOR = '|';

    private JoinRequestRules() {
    }

    /** The checks without a deny cooldown, kept for callers that do not track denials. */
    public static Decision decideRequest(boolean inClan, boolean clanOpen, boolean banned, boolean alreadyPending,
            int pendingCount, int maxPending) {
        return decideRequest(inClan, clanOpen, banned, alreadyPending, pendingCount, maxPending, false);
    }

    /**
     * @param inClan the player already belongs to a clan
     * @param clanOpen the target clan accepts anyone, so the player should use /f join
     * @param banned the player is banned from the target clan
     * @param alreadyPending the player already has a pending request to the target clan
     * @param pendingCount pending requests the target clan holds now
     * @param maxPending the most pending requests a clan keeps at once
     * @param deniedRecently the clan denied this player's last request and the deny cooldown has not passed
     */
    public static Decision decideRequest(boolean inClan, boolean clanOpen, boolean banned, boolean alreadyPending,
            int pendingCount, int maxPending, boolean deniedRecently) {
        if (inClan) {
            return Decision.ALREADY_IN_CLAN;
        }
        if (clanOpen) {
            return Decision.CLAN_OPEN;
        }
        if (banned) {
            return Decision.BANNED;
        }
        if (alreadyPending) {
            return Decision.ALREADY_PENDING;
        }
        if (deniedRecently) {
            return Decision.DENIED_RECENTLY;
        }
        if (pendingCount >= maxPending) {
            return Decision.FULL;
        }
        return Decision.ALLOWED;
    }

    /** The stored value for a request made at {@code createdAt} (epoch millis) by a player with this name. */
    public static String encode(long createdAt, String name) {
        return createdAt + String.valueOf(SEPARATOR) + name;
    }

    /** The request time, or 0 for a legacy value that has none. */
    public static long createdAt(String stored) {
        int at = stored == null ? -1 : stored.indexOf(SEPARATOR);
        if (at <= 0) {
            return 0L;
        }
        try {
            return Long.parseLong(stored.substring(0, at));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** The player name inside a stored value. */
    public static String name(String stored) {
        if (stored == null) {
            return null;
        }
        int at = stored.indexOf(SEPARATOR);
        if (at > 0 && createdAt(stored) > 0) {
            return stored.substring(at + 1);
        }
        return stored;
    }

    /** True when a request has waited at least {@code expireMillis}. A zero window, or a legacy request, never expires. */
    public static boolean expired(long createdAt, long now, long expireMillis) {
        return expireMillis > 0 && createdAt > 0 && now - createdAt >= expireMillis;
    }

    /** The player keys of the requests that have expired at {@code now}. The caller deletes them. */
    public static Set<String> expiredKeys(Map<String, String> pending, long now, long expireMillis) {
        Set<String> keys = new HashSet<>();
        for (Map.Entry<String, String> entry : pending.entrySet()) {
            if (expired(createdAt(entry.getValue()), now, expireMillis)) {
                keys.add(entry.getKey());
            }
        }
        return keys;
    }

    /** True while a denial recorded at {@code deniedAt} still blocks new requests. A zero window blocks nothing. */
    /**
     * Whether a review of a pending request should add the requester to the clan's invite list. Only an accept of a
     * requester who has no clan yet does; a request left behind by a player who joined another clan is dropped.
     */
    public static boolean inviteOnAccept(boolean approve, boolean requesterHasClan) {
        return approve && !requesterHasClan;
    }

    public static boolean deniedRecently(long deniedAt, long now, long cooldownMillis) {
        return cooldownMillis > 0 && deniedAt > 0 && now - deniedAt < cooldownMillis;
    }

    /** A member hears about a new request only when their rank can review it and their role grants invite. */
    public static boolean alertsRecipient(Rank rank, boolean inviteAllowed) {
        return rank != null && canReview(rank) && inviteAllowed;
    }

    /** True when a clan may send its next "new request" alert: never sent, or the cooldown has passed. */
    public static boolean alertDue(long lastAlertAt, long now, long cooldownMillis) {
        return lastAlertAt <= 0 || now - lastAlertAt >= cooldownMillis;
    }

    /**
     * Names that start with the typed text, ignoring case, in case-insensitive order. An empty prefix offers all of them.
     */
    public static List<String> namesStartingWith(Collection<String> names, String typed) {
        String prefix = typed == null ? "" : typed.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String name : names) {
            if (name != null && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                matches.add(name);
            }
        }
        Collections.sort(matches, Comparator.comparing(s -> s.toLowerCase(Locale.ROOT)));
        return matches;
    }

    /** Moderators and above accept or deny requests, the same bar as /f ban. */
    public static boolean canReview(Rank rank) {
        return rank != null && !rank.isLowerThan(Rank.MODERATOR);
    }

    /** A configured cap below one would refuse every request, so it is raised to one. */
    public static int clampCap(int configured) {
        return Math.max(1, configured);
    }
}
