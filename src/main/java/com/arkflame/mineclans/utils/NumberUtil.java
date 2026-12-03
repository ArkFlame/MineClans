package com.arkflame.mineclans.utils;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public class NumberUtil {
    /**
     * {@link DecimalFormat} is not thread-safe and is called from region threads
     * and async tasks, so each thread keeps its own instance.
     */
    private static final ThreadLocal<DecimalFormat> FORMAT = ThreadLocal.withInitial(() -> {
        DecimalFormat format = new DecimalFormat("#.#", DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setGroupingUsed(false);
        return format;
    });

    private static DecimalFormat formatter() {
        return FORMAT.get();
    }

    public static String formatBalance(double balance) {
        if (balance >= 1e9) {
            return formatter().format(balance / 1e9) + "B";
        } else if (balance >= 1e6) {
            return formatter().format(balance / 1e6) + "M";
        } else if (balance >= 1e3) {
            return formatter().format(balance / 1e3) + "K";
        } else {
            return formatter().format(balance);
        }
    }
    /** One decimal place. Divides as a double: integer division dropped the decimal (12.7 read as 12). */
    public static String formatPower(double power) {
        return formatter().format(Math.round(power * 10) / 10.0);
    }

    /** One decimal place, same rounding as {@link #formatPower}. */
    public static String formatScore(double score) {
        return formatter().format(Math.round(score * 10) / 10.0);
    }
}
