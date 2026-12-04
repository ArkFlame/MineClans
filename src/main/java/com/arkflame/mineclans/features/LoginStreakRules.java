package com.arkflame.mineclans.features;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Pure daily login streak rules. A "day" is a local calendar day in the configured zone. A login on a new day right
 * after the last counted day extends the streak (up to a cap); a login after a gap starts again at 1; a second login
 * on the same day changes nothing; a day before the last one (a clock or zone change) changes nothing and pays nothing.
 */
public final class LoginStreakRules {

    public static final int DEFAULT_CAP = 30;

    private LoginStreakRules() {
    }

    /** One login's outcome. {@code lastDay} is the day to store; {@code rewarded} means this login counts as a new day. */
    public static final class Step {
        public final int streak;
        public final long lastDay;
        public final boolean rewarded;
        public final boolean reset;

        Step(int streak, long lastDay, boolean rewarded, boolean reset) {
            this.streak = streak;
            this.lastDay = lastDay;
            this.rewarded = rewarded;
            this.reset = reset;
        }
    }

    /** Parses a configured zone id. Blank, null or unknown ids fall back to UTC so a typo never breaks logins. */
    public static ZoneId zone(String id) {
        if (id == null || id.trim().isEmpty()) {
            return ZoneId.of("UTC");
        }
        try {
            return ZoneId.of(id.trim());
        } catch (DateTimeException e) {
            return ZoneId.of("UTC");
        }
    }

    /** The local epoch day that contains an instant in the given zone. */
    public static long dayOf(long epochMillis, ZoneId zone) {
        return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay();
    }

    /**
     * Applies one login.
     *
     * @param lastDay the last counted day, or null when the player has never logged in
     * @param previousStreak the streak stored with {@code lastDay}
     * @param today the login's epoch day
     * @param cap the highest streak counted (at least 1)
     */
    public static Step step(Long lastDay, int previousStreak, long today, int cap) {
        int limit = Math.max(1, cap);
        if (lastDay == null) {
            return new Step(1, today, true, false);
        }
        if (today == lastDay) {
            return new Step(previousStreak, lastDay, false, false);
        }
        if (today < lastDay) {
            return new Step(previousStreak, lastDay, false, false);
        }
        if (today == lastDay + 1) {
            return new Step(Math.min(Math.max(1, previousStreak) + 1, limit), today, true, false);
        }
        return new Step(1, today, true, true);
    }

    /** Money for a streak day: the per-day amount times the streak, never negative. */
    public static double money(double perDay, int streak) {
        if (perDay <= 0.0 || streak <= 0) {
            return 0.0;
        }
        return perDay * streak;
    }

    /** Fills {@code %player%} and {@code %streak%} in a reward command. */
    public static String command(String template, String player, int streak) {
        return template.replace("%player%", player).replace("%streak%", Integer.toString(streak));
    }
}
