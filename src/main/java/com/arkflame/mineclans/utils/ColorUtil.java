package com.arkflame.mineclans.utils;

import java.util.regex.Pattern;

import com.arkflame.mineclans.modernlib.utils.ChatColors;

/**
 * Central entry point for colour handling.
 *
 * <p>Translation (legacy {@code &} codes, {@code &x&R&R&G&G&B&B}, {@code <#RRGGBB>} / {@code &#RRGGBB},
 * {@code <gradient:...>} and {@code <rainbow>} tags) is delegated to {@link ChatColors}, which degrades
 * hex to the nearest legacy colour on servers older than 1.16. Clan text is stored raw so colours survive
 * and is translated at display time; {@link #visibleLength(String)} is the length used for validation.
 * {@link #strip(String)} removes every colour form for senders without {@link #COLOR_PERMISSION}.
 */
public final class ColorUtil {
    /** Permission that allows a player to store coloured clan text. Default true in plugin.yml. */
    public static final String COLOR_PERMISSION = "mineclans.color";
    /** Upper bound on the raw stored length, so colour codes cannot blow past database column sizes. */
    public static final int MAX_RAW_LENGTH = 512;

    private static final Pattern TAG = Pattern.compile("</?(gradient(:[^>]*)?|rainbow)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEX = Pattern.compile("<#[0-9a-fA-F]{6}>|&?#[0-9a-fA-F]{6}(?![0-9a-fA-F])");
    private static final Pattern LEGACY = Pattern.compile("[&§][0-9a-fA-FklmnorKLMNORxX]");

    private ColorUtil() {
    }

    /** Translates every colour form using the server's detected RGB support. */
    public static String translate(String text) {
        return ChatColors.color(text);
    }

    /** Translates every colour form; {@code supportsRgb=false} forces legacy fallback colours. */
    public static String translate(String text, boolean supportsRgb) {
        return ChatColors.color(text, supportsRgb);
    }

    /**
     * Neutralises the characters that must never reach stored or displayed text: the section sign
     * (which would let a player inject colour codes that bypass the permission gate) and ISO control
     * characters such as newlines and tabs. Ampersand codes and hex tags are kept as typed.
     */
    public static String sanitize(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(raw.length());
        raw.codePoints().forEach(cp -> {
            if (cp != '§' && !Character.isISOControl(cp)) {
                out.appendCodePoint(cp);
            }
        });
        return out.toString().trim();
    }

    /**
     * Returns the text to store for a sender: sanitised raw text when they may use colour, otherwise the
     * visible text only.
     */
    public static String storable(String raw, boolean allowColor) {
        String sanitized = sanitize(raw);
        return allowColor ? sanitized : strip(sanitized);
    }

    /** Number of visible code points once every colour form is removed. */
    public static int visibleLength(String raw) {
        String visible = strip(sanitize(raw));
        return visible == null ? 0 : visible.codePointCount(0, visible.length());
    }

    /**
     * Cuts an already translated string to {@code maxVisible} visible characters. Section-sign
     * codes (including the multi-part RGB form) cost nothing and are never split, so the cut
     * cannot leave a dangling {@code §} that would render as garbage in an inventory title.
     */
    public static String truncateVisible(String translated, int maxVisible) {
        if (translated == null || maxVisible <= 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(translated.length());
        int visible = 0;
        for (int i = 0; i < translated.length(); i++) {
            if (visible == maxVisible) {
                break;
            }
            char c = translated.charAt(i);
            if (c == '§') {
                if (i + 1 >= translated.length()) {
                    // A trailing lone section sign has no code to pair with; drop it.
                    break;
                }
                out.append(c).append(translated.charAt(++i));
                continue;
            }
            out.append(c);
            visible++;
        }
        return out.toString();
    }

    /** Removes all colour codes, hex tags, gradient and rainbow tags, keeping the visible text. */
    public static String strip(String text) {
        if (text == null) {
            return null;
        }
        String stripped = TAG.matcher(text).replaceAll("");
        stripped = HEX.matcher(stripped).replaceAll("");
        return LEGACY.matcher(stripped).replaceAll("");
    }
}
