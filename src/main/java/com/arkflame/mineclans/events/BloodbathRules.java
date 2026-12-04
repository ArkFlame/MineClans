package com.arkflame.mineclans.events;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Pure kill validity and winner selection for the Bloodbath event (no Bukkit, no clock reads).
 * Clans are identified by their id strings; {@code null} means the player has no clan.
 */
public final class BloodbathRules {
    /** Sentinel for "this killer never killed this victim" in cooldown checks. */
    public static final long NEVER = Long.MIN_VALUE;

    private BloodbathRules() {
    }

    /** Why a kill did or did not count. Only {@link #COUNTED} adds to a clan's score. */
    public enum Verdict {
        COUNTED,
        NO_KILLER_CLAN,
        NO_VICTIM_CLAN,
        SAME_CLAN,
        ALLY_NOT_ALLOWED,
        VICTIM_NOT_REVEALED,
        ON_COOLDOWN
    }

    /**
     * Judges one player kill.
     *
     * @param lastSameVictimKillMillis when this killer last killed this same victim, or {@link #NEVER}
     * @param cooldownMillis repeat window for the same victim; zero or less disables the check
     */
    public static Verdict judgeKill(String killerClan, String victimClan, boolean allied, boolean alliesCount,
            boolean victimRevealed, long lastSameVictimKillMillis, long now, long cooldownMillis) {
        if (killerClan == null) {
            return Verdict.NO_KILLER_CLAN;
        }
        if (victimClan == null) {
            return Verdict.NO_VICTIM_CLAN;
        }
        if (killerClan.equals(victimClan)) {
            return Verdict.SAME_CLAN;
        }
        if (allied && !alliesCount) {
            return Verdict.ALLY_NOT_ALLOWED;
        }
        if (!victimRevealed) {
            return Verdict.VICTIM_NOT_REVEALED;
        }
        if (cooldownMillis > 0 && lastSameVictimKillMillis != NEVER && now - lastSameVictimKillMillis < cooldownMillis) {
            return Verdict.ON_COOLDOWN;
        }
        return Verdict.COUNTED;
    }

    /**
     * Winner by most kills. Returns {@code null} when no clan has at least one kill (no winner is announced).
     * Ties go to the clan that reached the shared maximum first, using {@code reachedAt} (the time of each clan's
     * last kill); a clan missing from {@code reachedAt} loses such a tie. Remaining ties sort by clan id.
     */
    public static String winner(Map<String, Long> killsByClan, Map<String, Long> reachedAt) {
        long max = 0;
        for (Long kills : killsByClan.values()) {
            if (kills != null && kills > max) {
                max = kills;
            }
        }
        if (max <= 0) {
            return null;
        }
        String best = null;
        long bestTime = Long.MAX_VALUE;
        for (Map.Entry<String, Long> entry : killsByClan.entrySet()) {
            Long kills = entry.getValue();
            if (kills == null || kills != max) {
                continue;
            }
            Long time = reachedAt.get(entry.getKey());
            long t = time == null ? Long.MAX_VALUE : time;
            if (best == null || t < bestTime || (t == bestTime && entry.getKey().compareTo(best) < 0)) {
                best = entry.getKey();
                bestTime = t;
            }
        }
        return best;
    }

    /**
     * Thread-safe kill counter for one running Bloodbath. Safe to call from the kill listener and the timer thread
     * without Bukkit; no Bukkit types are used here.
     */
    public static final class Tally {
        private final ConcurrentHashMap<String, LongAdder> kills = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<String, AtomicLong> lastKillAt = new ConcurrentHashMap<>();

        public void recordKill(String clan, long now) {
            kills.computeIfAbsent(clan, k -> new LongAdder()).increment();
            lastKillAt.computeIfAbsent(clan, k -> new AtomicLong(Long.MIN_VALUE)).accumulateAndGet(now, Math::max);
        }

        public long killsOf(String clan) {
            LongAdder adder = kills.get(clan);
            return adder == null ? 0 : adder.sum();
        }

        /** Winner over the current counts; {@code null} when nobody has a kill. */
        public String winner() {
            Map<String, Long> counts = new HashMap<>();
            Map<String, Long> times = new HashMap<>();
            for (Map.Entry<String, LongAdder> entry : kills.entrySet()) {
                counts.put(entry.getKey(), entry.getValue().sum());
                AtomicLong time = lastKillAt.get(entry.getKey());
                if (time != null) {
                    times.put(entry.getKey(), time.get());
                }
            }
            return BloodbathRules.winner(counts, times);
        }

        public void reset() {
            kills.clear();
            lastKillAt.clear();
        }
    }
}
