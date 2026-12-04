package com.arkflame.mineclans.utils;

import java.math.BigDecimal;

/**
 * The one parser for money amounts typed by a player: /f deposit, /f withdraw, the bank chat prompt.
 *
 * <p>Accepts only a plain positive decimal: digits, at most one dot, at most {@link #MAX_LENGTH} characters
 * (surrounding spaces are trimmed first). Java-only syntax is refused on purpose: {@code NaN}, {@code Infinity},
 * {@code 5d}, hex floats, scientific notation such as {@code 1e9}, signs, and locale commas. A value that is not a
 * finite positive number yields {@link Double#NaN} from {@link #parse}, so callers test with {@link #isValid}.
 */
public final class AmountParser {
    /** Longest accepted text after trimming. Caps the work done on a hostile 10k-character chat line. */
    public static final int MAX_LENGTH = 15;
    /** Longest echo of a refused typed line in a message. */
    public static final int ECHO_LENGTH = 32;

    private AmountParser() {
    }

    /** @return the amount, or {@link Double#NaN} when the text is not a valid positive amount */
    public static double parse(String text) {
        if (!isValid(text)) {
            return Double.NaN;
        }
        return Double.parseDouble(text.trim());
    }

    /** @return true when {@link #parse} would return a finite positive amount for this text */
    public static boolean isValid(String text) {
        return isPlainDecimal(text) && Double.parseDouble(text.trim()) > 0;
    }

    /**
     * @return true when a number from config is a payable amount: finite, positive, and written as the plain decimal
     *         {@link #isValid} accepts (so a huge value such as 1e300 is refused)
     */
    public static boolean isRewardAmount(double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) {
            return false;
        }
        return isValid(BigDecimal.valueOf(amount).toPlainString());
    }

    /**
     * Text to show back to the player for a refused amount: at most {@link #ECHO_LENGTH} characters, colour
     * codes ({@code &} or section sign) removed so a typed line cannot restyle the message.
     */
    public static String echo(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replace("&", "").replace("§", "");
        return s.length() > ECHO_LENGTH ? s.substring(0, ECHO_LENGTH) : s;
    }

    private static boolean isPlainDecimal(String text) {
        if (text == null) {
            return false;
        }
        String s = text.trim();
        if (s.isEmpty() || s.length() > MAX_LENGTH) {
            return false;
        }
        boolean digit = false;
        boolean dot = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                digit = true;
            } else if (c == '.' && !dot) {
                dot = true;
            } else {
                return false;
            }
        }
        return digit;
    }
}
