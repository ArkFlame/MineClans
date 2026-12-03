package com.arkflame.mineclans.modernlib.utils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

public final class ChatColors {
    public static final char COLOR_CHAR = '\u00A7';
    public static final Pattern HEX_PATTERN = Pattern.compile("<#([0-9a-fA-F]{6})>|&?#([0-9a-fA-F]{6})(?![0-9a-fA-F])");
    private static final Pattern GRADIENT = Pattern.compile(
            "<gradient:#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}):#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})>(.*?)</gradient>",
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
        Matcher matcher = GRADIENT.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            int start = parseRgb(matcher.group(1));
            int end = parseRgb(matcher.group(2));
            int[] characters = matcher.group(3).codePoints().toArray();
            StringBuilder gradient = new StringBuilder();
            StringBuilder styles = new StringBuilder();
            int length = 0;
            for (int i = 0; i < characters.length; i++) {
                if (isLegacyCode(characters, i)) i++;
                else length++;
            }
            int position = 0;
            for (int i = 0; i < characters.length; i++) {
                if (isLegacyCode(characters, i)) {
                    char code = Character.toLowerCase((char) characters[++i]);
                    if (code >= 'k' && code <= 'o') styles.append(COLOR_CHAR).append(code);
                    else styles.setLength(0);
                    continue;
                }
                double fraction = length < 2 ? 0 : position++ / (double) (length - 1);
                int shade = 0;
                for (int shift = 16; shift >= 0; shift -= 8) {
                    int from = (start >> shift) & 255;
                    int to = (end >> shift) & 255;
                    shade |= (int) Math.round(from + (to - from) * fraction) << shift;
                }
                gradient.append(encode(shade, supportsRgb)).append(styles).appendCodePoint(characters[i]);
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(gradient.toString()));
        }
        return ChatColor.translateAlternateColorCodes('&', hex(matcher.appendTail(buffer).toString(), supportsRgb));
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
