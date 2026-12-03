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
