package com.arkflame.mineclans.radar;

/**
 * Pure rules for the radar glow: which scoreboard team a relation colours, and when a glow effect is due again.
 * No Bukkit or PacketEvents types, so the rules run in plain unit tests.
 */
public final class RadarGlowRules {
    /** Team names are shared by every radar viewer's client, and legacy clients cap them at 16 characters. */
    static final String TEAM_MEMBER = "mcg_member";
    static final String TEAM_ALLY = "mcg_ally";
    static final String TEAM_ENEMY = "mcg_enemy";

    private RadarGlowRules() {
    }

    /** Team a relation glows with (its colour comes from the team), or null for an ignored relation. */
    public static String teamName(RadarRules.Relation relation) {
        switch (relation) {
            case MEMBER:
                return TEAM_MEMBER;
            case ALLY:
                return TEAM_ALLY;
            case ENEMY:
                return TEAM_ENEMY;
            default:
                return null;
        }
    }

    /**
     * True when the glow effect should be sent again: never sent before ({@code lastSentMillis} equal to
     * {@link Long#MIN_VALUE}), or {@code periodMillis} or more have passed since it was last sent.
     */
    public static boolean refreshDue(long lastSentMillis, long nowMillis, long periodMillis) {
        if (lastSentMillis == Long.MIN_VALUE) {
            return true;
        }
        return nowMillis - lastSentMillis >= periodMillis;
    }
}
