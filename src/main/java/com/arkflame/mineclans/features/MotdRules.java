package com.arkflame.mineclans.features;

import java.util.Locale;
import java.util.regex.Pattern;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.utils.ColorUtil;

/**
 * Pure rules for the clan MOTD: what text may be stored and shown, how long it may be, how colour is rendered and
 * when a join shows it again. No Bukkit calls here, so every rule is tested on the host.
 */
public final class MotdRules {
    public static final int DEFAULT_MAX_LENGTH = 120;
    public static final int DEFAULT_JOIN_DELAY_TICKS = 40;
    public static final int DEFAULT_THROTTLE_SECONDS = 300;
    private static final int MIN_LENGTH = 1;
    private static final int MAX_LENGTH = 256;
    private static final long MAX_JOIN_DELAY_TICKS = 1200L;

    /** MiniMessage click, hover and other interactive tags, opening or closing. */
    private static final Pattern INTERACTIVE_TAG = Pattern.compile(
            "</?\\s*(click|hover|insertion|font|key|selector|score|nbt|translate|lang|keybind|gradient|rainbow"
                    + "|transition|reset|obf|obfuscated)[^>]*>",
            Pattern.CASE_INSENSITIVE);
    /** The ampersand form of the obfuscation code. The section form is removed with every other section sign. */
    private static final Pattern OBFUSCATION = Pattern.compile("&[kK]");

    private MotdRules() {
    }

    /**
     * Removes the formatting a clan MOTD must never carry: section signs, obfuscation, JSON component braces and
     * click or hover tags. Colour codes and hex colours that remain are kept as typed.
     */
    public static String sanitize(String raw) {
        if (raw == null) {
            return null;
        }
        String text = ColorUtil.sanitize(raw);
        text = INTERACTIVE_TAG.matcher(text).replaceAll("");
        text = OBFUSCATION.matcher(text).replaceAll("");
        text = text.replace("{", "").replace("}", "");
        return text.trim();
    }

    /** Number of visible characters once every colour form is removed. */
    public static int visibleLength(String raw) {
        return ColorUtil.visibleLength(raw);
    }

    /**
     * The text to show for a stored MOTD: sanitised again (stored values may predate a rule), coloured for the
     * server's colour support and cut to {@code maxVisible} visible characters.
     */
    public static String render(String stored, int maxVisible, boolean supportsRgb) {
        return renderWith(stored, maxVisible, text -> ColorUtil.translate(text, supportsRgb));
    }

    /** {@link #render(String, int, boolean)} using the colour support the server detected at start-up. */
    public static String renderForServer(String stored, int maxVisible) {
        return renderWith(stored, maxVisible, ColorUtil::translate);
    }

    private static String renderWith(String stored, int maxVisible, java.util.function.UnaryOperator<String> colour) {
        String clean = sanitize(stored);
        if (clean == null || clean.isEmpty()) {
            return "";
        }
        String translated = colour.apply(clean);
        if (visibleLength(clean) > maxVisible) {
            translated = ColorUtil.truncateVisible(translated, maxVisible);
        }
        return translated;
    }

    /** The configured maximum visible length, or the default when the value is not a number. */
    public static int maxLength(Object configured) {
        if (!(configured instanceof Number)) {
            return DEFAULT_MAX_LENGTH;
        }
        int value = ((Number) configured).intValue();
        return Math.max(MIN_LENGTH, Math.min(MAX_LENGTH, value));
    }

    /** The configured join delay in ticks, bounded to between zero and one minute. */
    public static long joinDelayTicks(Object configured) {
        if (!(configured instanceof Number)) {
            return DEFAULT_JOIN_DELAY_TICKS;
        }
        long value = ((Number) configured).longValue();
        return Math.max(0L, Math.min(MAX_JOIN_DELAY_TICKS, value));
    }

    /** The configured per-player throttle in milliseconds. Zero or negative values mean no throttle. */
    public static long throttleMillis(Object configuredSeconds) {
        double seconds = configuredSeconds instanceof Number
                ? ((Number) configuredSeconds).doubleValue() : DEFAULT_THROTTLE_SECONDS;
        if (Double.isNaN(seconds) || seconds <= 0) {
            return 0L;
        }
        return (long) (seconds * 1000d);
    }

    /** True when the player was shown a MOTD less than {@code throttleMillis} before {@code nowMillis}. */
    public static boolean throttled(Long lastShownMillis, long nowMillis, long throttleMillis) {
        return lastShownMillis != null && throttleMillis > 0 && nowMillis - lastShownMillis < throttleMillis;
    }

    /** Whether a join should show the MOTD at all. */
    public static boolean showOnJoin(boolean featureEnabled, boolean showOnJoinSetting, String motd) {
        return featureEnabled && showOnJoinSetting && motd != null && !motd.trim().isEmpty();
    }

    /** The lowest rank allowed to set the MOTD, from the {@code who-may-set} config value. */
    public static Rank whoMaySet(String configured) {
        if (configured == null) {
            return Rank.MODERATOR;
        }
        try {
            return Rank.valueOf(configured.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Rank.MODERATOR;
        }
    }
}
