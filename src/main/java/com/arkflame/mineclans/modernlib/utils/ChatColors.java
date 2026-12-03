package com.arkflame.mineclans.modernlib.utils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

public final class ChatColors {
    public static final char COLOR_CHAR = '§';
    public static final Pattern HEX_PATTERN = Pattern.compile("<#([0-9a-fA-F]{6})>|&?#([0-9a-fA-F]{6})(?![0-9a-fA-F])");
    /** BungeeCord-style hex written with legacy codes: {@code &x&R&R&G&G&B&B}. */
    private static final Pattern BUNGEE_HEX = Pattern.compile("&[xX]((?:&[0-9a-fA-F]){6})");
    /** {@code <gradient:#a:#b>} with two or more stops, e.g. {@code <gradient:#f00:#0f0:#00f>}. */
    private static final Pattern GRADIENT = Pattern.compile(
            "<gradient:((?:#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}))(?::#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}))+)>(.*?)</gradient>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    /** {@code <rainbow>text</rainbow>}: one full hue cycle across the visible characters. */
    private static final Pattern RAINBOW = Pattern.compile("<rainbow>(.*?)</rainbow>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final int[] LEGACY = {0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa,
            0xffaa00, 0xaaaaaa, 0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff};
    private static volatile boolean rgb = true;

    private ChatColors() {
    }

    public static void configureServerVersion() {
        Matcher version = Pattern.compile("^(\\d+)\\.(\\d+)").matcher(Bukkit.getBukkitVersion());
        if (version.find()) {
            rgb = Integer.parseInt(version.group(1)) > 1 || Integer.parseInt(version.group(2)) >= 16;
        }
    }

    public static String color(String text) {
        return color(text, rgb);
    }

    public static String color(String text, boolean supportsRgb) {
        if (text == null) {
            return null;
        }
        String working = bungee(text, supportsRgb);
        working = gradient(working, supportsRgb);
        working = rainbow(working, supportsRgb);
        return ChatColor.translateAlternateColorCodes('&', hex(working, supportsRgb));
    }

    private static boolean isLegacyCode(int[] characters, int index) {
        return index + 1 < characters.length && (characters[index] == '&' || characters[index] == COLOR_CHAR)
                && "0123456789abcdefklmnor".indexOf(Character.toLowerCase(characters[index + 1])) >= 0;
    }

    public static List<String> color(List<String> text) {
        text.replaceAll(ChatColors::color);
        return text;
    }

    public static void sendMessage(CommandSender recipient, String text) {
        recipient.sendMessage(color(text));
    }

    public static String hex(String text) {
        return hex(text, rgb);
    }

    private static String hex(String text, boolean supportsRgb) {
        Matcher matcher = HEX_PATTERN.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String hex = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            matcher.appendReplacement(buffer, encode(parseRgb(hex), supportsRgb));
        }
        return matcher.appendTail(buffer).toString();
    }

    /** Converts {@code &x&R&R&G&G&B&B} into one colour, the form Bukkit's translator cannot read. */
    private static String bungee(String text, boolean supportsRgb) {
        if (text.indexOf('x') < 0 && text.indexOf('X') < 0) {
            return text;
        }
        Matcher matcher = BUNGEE_HEX.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String digits = matcher.group(1);
            StringBuilder hex = new StringBuilder(6);
            for (int i = 1; i < digits.length(); i += 2) {
                hex.append(digits.charAt(i));
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(
                    encode(parseRgb(hex.toString()), supportsRgb)));
        }
        return matcher.appendTail(buffer).toString();
    }

    private static String gradient(String text, boolean supportsRgb) {
        Matcher matcher = GRADIENT.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String[] stopDigits = matcher.group(1).replace("#", "").split(":");
            int[] stops = new int[stopDigits.length];
            for (int i = 0; i < stops.length; i++) {
                stops[i] = parseRgb(stopDigits[i]);
            }
            int[] characters = matcher.group(2).codePoints().toArray();
            StringBuilder gradient = new StringBuilder();
            StringBuilder styles = new StringBuilder();
            int length = visibleLength(characters);
            int position = 0;
            for (int i = 0; i < characters.length; i++) {
                if (isLegacyCode(characters, i)) {
                    char code = Character.toLowerCase((char) characters[++i]);
                    if (code >= 'k' && code <= 'o') styles.append(COLOR_CHAR).append(code);
                    else styles.setLength(0);
                    continue;
                }
                double fraction = length < 2 ? 0 : position++ / (double) (length - 1);
                gradient.append(encode(sample(stops, fraction), supportsRgb)).append(styles)
                        .appendCodePoint(characters[i]);
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(gradient.toString()));
        }
        return matcher.appendTail(buffer).toString();
    }

    private static String rainbow(String text, boolean supportsRgb) {
        Matcher matcher = RAINBOW.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            int[] characters = matcher.group(1).codePoints().toArray();
            int length = visibleLength(characters);
            StringBuilder out = new StringBuilder();
            int position = 0;
            for (int i = 0; i < characters.length; i++) {
                if (isLegacyCode(characters, i)) {
                    out.append(COLOR_CHAR).append((char) characters[++i]);
                    continue;
                }
                double hue = position++ * 360.0 / Math.max(1, length);
                out.append(encode(hsvToRgb(hue), supportsRgb)).appendCodePoint(characters[i]);
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(out.toString()));
        }
        return matcher.appendTail(buffer).toString();
    }

    private static int visibleLength(int[] characters) {
        int length = 0;
        for (int i = 0; i < characters.length; i++) {
            if (isLegacyCode(characters, i)) i++;
            else length++;
        }
        return length;
    }

    /** Linear interpolation across the stops; {@code t} runs from 0 (first stop) to 1 (last stop). */
    static int sample(int[] stops, double t) {
        if (stops.length == 1) {
            return stops[0];
        }
        double scaled = t * (stops.length - 1);
        int segment = Math.min((int) Math.floor(scaled), stops.length - 2);
        double local = scaled - segment;
        int start = stops[segment];
        int end = stops[segment + 1];
        int shade = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = (start >> shift) & 255;
            int to = (end >> shift) & 255;
            shade |= (int) Math.round(from + (to - from) * local) << shift;
        }
        return shade;
    }

    /** Full-saturation, full-value hue (0-360) as 0xRRGGBB. */
    static int hsvToRgb(double hue) {
        double h = (hue % 360 + 360) % 360 / 60.0;
        int sector = (int) Math.floor(h) % 6;
        double f = h - Math.floor(h);
        double q = 1 - f;
        double r;
        double g;
        double b;
        switch (sector) {
            case 0: r = 1; g = f; b = 0; break;
            case 1: r = q; g = 1; b = 0; break;
            case 2: r = 0; g = 1; b = f; break;
            case 3: r = 0; g = q; b = 1; break;
            case 4: r = f; g = 0; b = 1; break;
            default: r = 1; g = 0; b = q; break;
        }
        return ((int) Math.round(r * 255) << 16) | ((int) Math.round(g * 255) << 8) | (int) Math.round(b * 255);
    }

    private static int parseRgb(String digits) {
        if (digits.length() == 3) {
            digits = "" + digits.charAt(0) + digits.charAt(0) + digits.charAt(1) + digits.charAt(1)
                    + digits.charAt(2) + digits.charAt(2);
        }
        return Integer.parseInt(digits, 16);
    }

    private static String encode(int color, boolean supportsRgb) {
        if (supportsRgb) {
            StringBuilder encoded = new StringBuilder(14).append(COLOR_CHAR).append('x');
            for (int shift = 20; shift >= 0; shift -= 4) {
                encoded.append(COLOR_CHAR).append(Character.forDigit((color >> shift) & 15, 16));
            }
            return encoded.toString();
        }
        int nearest = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < LEGACY.length; i++) {
            int distance = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                int delta = ((color >> shift) & 255) - ((LEGACY[i] >> shift) & 255);
                distance += delta * delta;
            }
            if (distance < bestDistance) {
                nearest = i;
                bestDistance = distance;
            }
        }
        return "" + COLOR_CHAR + Character.forDigit(nearest, 16);
    }
}
