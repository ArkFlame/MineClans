package com.arkflame.mineclans.utils;

import java.util.regex.Pattern;

import com.arkflame.mineclans.modernlib.utils.ChatColors;

/**
 * Central entry point for colour handling.
 *
 * <p>Translation (legacy {@code &} codes, {@code <#RRGGBB>} / {@code &#RRGGBB} hex and
 * {@code <gradient:...>} tags) is delegated to {@link ChatColors}, which degrades hex to the
 * nearest legacy colour on servers older than 1.16. {@link #strip(String)} removes every
 * colour form so plain-text consumers (database names, webhooks) never see raw tags.
 */
public final class ColorUtil {
    private static final Pattern GRADIENT_TAG = Pattern.compile("</?gradient(:[^>]*)?>", Pattern.CASE_INSENSITIVE);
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

    /** Removes all colour codes, hex tags and gradient tags, keeping the visible text. */
    public static String strip(String text) {
        if (text == null) {
            return null;
        }
        String stripped = GRADIENT_TAG.matcher(text).replaceAll("");
        stripped = HEX.matcher(stripped).replaceAll("");
        return LEGACY.matcher(stripped).replaceAll("");
    }
}
