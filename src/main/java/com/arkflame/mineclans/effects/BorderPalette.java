package com.arkflame.mineclans.effects;

import java.util.EnumMap;
import java.util.Map;

import org.bukkit.configuration.ConfigurationSection;

/** Border colours parsed from border-effects.yml. */
public final class BorderPalette {
    private final Map<BorderRelation, Integer> colors = new EnumMap<>(BorderRelation.class);
    private final Map<BorderRelation, float[]> dust = new EnumMap<>(BorderRelation.class);

    public static BorderPalette defaults() {
        BorderPalette palette = new BorderPalette();
        palette.put(BorderRelation.OWN, "#55FF55");
        palette.put(BorderRelation.ALLY, "#55FFFF");
        palette.put(BorderRelation.ENEMY, "#FF5555");
        palette.put(BorderRelation.NEUTRAL, "#FFFF55");
        palette.put(BorderRelation.WILDERNESS, "#AAAAAA");
        return palette;
    }

    public void put(BorderRelation relation, String color) {
        int rgb = parse(color, 0xAAAAAA);
        colors.put(relation, rgb);
        dust.put(relation, new float[] {
                ((rgb >> 16) & 0xFF) / 255.0f,
                ((rgb >> 8) & 0xFF) / 255.0f,
                (rgb & 0xFF) / 255.0f
        });
    }

    public int rgb(BorderRelation relation) {
        Integer color = colors.get(relation);
        return color == null ? 0xAAAAAA : color;
    }

    public float[] dust(BorderRelation relation) {
        float[] value = dust.get(relation);
        return value == null ? new float[] {0.66f, 0.66f, 0.66f} : value;
    }

    public static int parse(String color, int fallback) {
        if (color == null) {
            return fallback;
        }
        String value = color.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        try {
            int rgb = Integer.parseInt(value, 16);
            return value.length() > 6 ? rgb & 0xFFFFFF : rgb;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /** Reads the palette from an already loaded configuration file. */
    public static BorderPalette fromSection(ConfigurationSection section) {
        BorderPalette palette = defaults();
        if (section == null) {
            return palette;
        }
        for (BorderRelation relation : BorderRelation.values()) {
            String key = relation.key();
            String color = section.getString(key);
            if (color == null && relation == BorderRelation.WILDERNESS) {
                color = section.getString("wild");
            }
            if (color != null) {
                palette.put(relation, color);
            }
        }
        return palette;
    }
}
