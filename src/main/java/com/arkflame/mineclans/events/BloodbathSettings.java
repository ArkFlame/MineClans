package com.arkflame.mineclans.events;

/**
 * Settings for a Bloodbath event preset, read from the {@code bloodbath:} section of a custom event. Values are
 * clamped to sane ranges so a typo in events.yml cannot disable the reveal or spam updates.
 */
public final class BloodbathSettings {
    public static final double DEFAULT_REVEAL_RADIUS = 100.0;
    public static final int DEFAULT_UPDATE_TICKS = 20;
    public static final int DEFAULT_REPEAT_COOLDOWN_SECONDS = 60;

    private final double revealRadius;
    private final boolean revealAll;
    private final boolean alliesCount;
    private final int updateTicks;
    private final int repeatCooldownSeconds;

    public BloodbathSettings(double revealRadius, boolean revealAll, boolean alliesCount, int updateTicks,
            int repeatCooldownSeconds) {
        this.revealRadius = revealRadius <= 0 ? DEFAULT_REVEAL_RADIUS : Math.min(revealRadius, 1000.0);
        this.revealAll = revealAll;
        this.alliesCount = alliesCount;
        this.updateTicks = updateTicks < 1 ? DEFAULT_UPDATE_TICKS : Math.min(updateTicks, 200);
        this.repeatCooldownSeconds = repeatCooldownSeconds < 0 ? 0 : Math.min(repeatCooldownSeconds, 3600);
    }

    public static BloodbathSettings defaults() {
        return new BloodbathSettings(DEFAULT_REVEAL_RADIUS, false, false, DEFAULT_UPDATE_TICKS,
                DEFAULT_REPEAT_COOLDOWN_SECONDS);
    }

    /** Blocks; players closer than this (same world) reveal to each other. */
    public double getRevealRadius() {
        return revealRadius;
    }

    /** True for {@code reveal-mode: all} (every player is revealed), false for {@code nearby}. */
    public boolean isRevealAll() {
        return revealAll;
    }

    public boolean isAlliesCount() {
        return alliesCount;
    }

    public int getUpdateTicks() {
        return updateTicks;
    }

    public int getRepeatCooldownSeconds() {
        return repeatCooldownSeconds;
    }

    public long getRepeatCooldownMillis() {
        return repeatCooldownSeconds * 1000L;
    }
}
