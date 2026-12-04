package com.arkflame.mineclans.radar;

import org.bukkit.ChatColor;

import com.arkflame.mineclans.MineClans;

/** Values read from radar.yml, with safe fallbacks for missing or invalid entries. */
public final class RadarSettings {
    private final boolean enabled;
    private final double radius;
    private final boolean includeEnemies;
    private final int maxTargets;
    private final String memberColour;
    private final String allyColour;
    private final String enemyColour;
    private final int intervalTicks;
    private final boolean glowEnabled;
    private final boolean trailEnabled;
    private final String trailParticle;

    private RadarSettings(boolean enabled, double radius, boolean includeEnemies, int maxTargets, String memberColour,
            String allyColour, String enemyColour, int intervalTicks, boolean glowEnabled, boolean trailEnabled,
            String trailParticle) {
        this.enabled = enabled;
        this.radius = radius;
        this.includeEnemies = includeEnemies;
        this.maxTargets = maxTargets;
        this.memberColour = memberColour;
        this.allyColour = allyColour;
        this.enemyColour = enemyColour;
        this.intervalTicks = Math.max(1, Math.min(200, intervalTicks));
        this.glowEnabled = glowEnabled;
        this.trailEnabled = trailEnabled;
        this.trailParticle = trailParticle;
    }

    /** Reads radar.yml through ConfigService. The radius is clamped to 1..512 blocks, the cap to 1..20 targets. */
    public static RadarSettings read(MineClans plugin) {
        com.arkflame.mineclans.services.ConfigService configs = plugin.getConfigService();
        String feature = RadarService.FEATURE;
        double radius = configs.getDouble(feature, "radius", 40);
        radius = Math.max(1, Math.min(512, radius));
        int cap = configs.getInt(feature, "max-targets", 5);
        cap = Math.max(1, Math.min(20, cap));
        int interval = configs.getInt(feature, "update-interval-ticks", 10);
        String particle = configs.get(feature, "trail.particle") instanceof String
                ? (String) configs.get(feature, "trail.particle") : "CRIT";
        return new RadarSettings(configs.isEnabled(feature), radius,
                configs.getBoolean(feature, "include-enemies", true), cap,
                colour(configs, feature, "colours.member", "&a"),
                colour(configs, feature, "colours.ally", "&9"),
                colour(configs, feature, "colours.enemy", "&c"), interval,
                configs.getBoolean(feature, "glow.enabled", false),
                configs.getBoolean(feature, "trail.enabled", false), particle.trim().isEmpty() ? "CRIT" : particle.trim());
    }

    /** glow.enabled: team-colour glow for PacketEvents 1.9+ viewers. Off by default. */
    public boolean isGlowEnabled() {
        return glowEnabled;
    }

    /** trail.enabled: a particle at each visible target, shown to the viewer only. Off by default. */
    public boolean isTrailEnabled() {
        return trailEnabled;
    }

    public String getTrailParticle() {
        return trailParticle;
    }

    private static String colour(com.arkflame.mineclans.services.ConfigService configs, String feature, String path,
            String fallback) {
        Object value = configs.get(feature, path);
        String raw = value instanceof String ? (String) value : fallback;
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    /** Passes per {@link #KEEPALIVE_TICKS} window: how many radar passes go by before an unchanged line is re-sent. */
    public int getKeepalivePasses() {
        return Math.max(1, (KEEPALIVE_TICKS + intervalTicks - 1) / intervalTicks);
    }

    public int getIntervalTicks() {
        return intervalTicks;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public double getRadius() {
        return radius;
    }

    public boolean isIncludeEnemies() {
        return includeEnemies;
    }

    public int getMaxTargets() {
        return maxTargets;
    }

    /** Colour prefix for a relation. Translated once when the settings are read, so a render only looks it up. */
    public String colourFor(RadarRules.Relation relation) {
        switch (relation) {
            case MEMBER:
                return memberColour;
            case ALLY:
                return allyColour;
            default:
                return enemyColour;
        }
    }

    /** Ticks between forced re-sends of an unchanged line, so the action bar does not fade out between updates. */
    public static final int KEEPALIVE_TICKS = 30;
}
