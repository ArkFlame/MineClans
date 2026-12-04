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

    private RadarSettings(boolean enabled, double radius, boolean includeEnemies, int maxTargets, String memberColour,
            String allyColour, String enemyColour) {
        this.enabled = enabled;
        this.radius = radius;
        this.includeEnemies = includeEnemies;
        this.maxTargets = maxTargets;
        this.memberColour = memberColour;
        this.allyColour = allyColour;
        this.enemyColour = enemyColour;
    }

    /** Reads radar.yml through ConfigService. The radius is clamped to 1..512 blocks, the cap to 1..20 targets. */
    public static RadarSettings read(MineClans plugin) {
        com.arkflame.mineclans.services.ConfigService configs = plugin.getConfigService();
        String feature = RadarService.FEATURE;
        double radius = configs.getDouble(feature, "radius", 40);
        radius = Math.max(1, Math.min(512, radius));
        int cap = configs.getInt(feature, "max-targets", 5);
        cap = Math.max(1, Math.min(20, cap));
        return new RadarSettings(configs.isEnabled(feature), radius,
                configs.getBoolean(feature, "include-enemies", true), cap,
                text(configs, feature, "colours.member", "&a"),
                text(configs, feature, "colours.ally", "&9"),
                text(configs, feature, "colours.enemy", "&c"));
    }

    private static String text(com.arkflame.mineclans.services.ConfigService configs, String feature, String path,
            String fallback) {
        Object value = configs.get(feature, path);
        return value instanceof String ? (String) value : fallback;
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

    /** Colour prefix for a relation; the line is built once per tick, so this only translates the stored codes. */
    public String colourFor(RadarRules.Relation relation) {
        switch (relation) {
            case MEMBER:
                return ChatColor.translateAlternateColorCodes('&', memberColour);
            case ALLY:
                return ChatColor.translateAlternateColorCodes('&', allyColour);
            default:
                return ChatColor.translateAlternateColorCodes('&', enemyColour);
        }
    }
}
