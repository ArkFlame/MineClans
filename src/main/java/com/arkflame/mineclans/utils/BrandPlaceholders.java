package com.arkflame.mineclans.utils;

import java.util.Locale;

/**
 * Values behind the {@code %brand%}, {@code %brand_plural%} and {@code %label%} placeholders in player-visible text.
 * Set at startup from branding.yml and commands.yml, then read by the message path. Internal ids, permission nodes and
 * the {@code %faction...%} placeholders are never rewritten here.
 */
public final class BrandPlaceholders {
    /** Default product name shown in text. */
    public static final String DEFAULT_NAME = "MineClans";
    /** Default lower-case plural used inside sentences. */
    public static final String DEFAULT_PLURAL = "clans";
    /** The name and plural that branding.yml {@code enabled: false} restores, as the older text read. */
    public static final String LEGACY_NAME = "Factions";
    public static final String LEGACY_PLURAL = "factions";
    /** The label text uses when no commands.yml resolution has run (tests, early startup). */
    public static final String DEFAULT_LABEL = "f";

    private static volatile String name = DEFAULT_NAME;
    private static volatile String plural = DEFAULT_PLURAL;
    private static volatile String label = DEFAULT_LABEL;

    private BrandPlaceholders() {
    }

    /** Sets the name and plural. Blank values fall back to the defaults. */
    public static void setBrand(String brandName, String brandPlural) {
        name = isBlank(brandName) ? DEFAULT_NAME : brandName.trim();
        plural = isBlank(brandPlural) ? name.toLowerCase(Locale.ROOT) : brandPlural.trim();
    }

    /** Sets the first remaining command label used in usage text. Blank values fall back to the default. */
    public static void setLabel(String primaryLabel) {
        label = isBlank(primaryLabel) ? DEFAULT_LABEL : primaryLabel.trim().toLowerCase(Locale.ROOT);
    }

    public static String name() {
        return name;
    }

    public static String plural() {
        return plural;
    }

    public static String label() {
        return label;
    }

    /** Replaces the three placeholders in {@code text}. Text without them is returned unchanged. */
    public static String apply(String text) {
        if (text == null || text.indexOf('%') < 0) {
            return text;
        }
        return text.replace("%brand_plural%", plural).replace("%brand%", name).replace("%label%", label);
    }

    /** Whether {@code raw} holds a placeholder whose value can change at runtime, so it must not be cached. */
    public static boolean isDynamic(String raw) {
        return raw != null && (raw.contains("%brand") || raw.contains("%label%"));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
