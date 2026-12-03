package com.arkflame.mineclans.chat;

import java.util.Map;

/**
 * Pure template rendering for chat. Placeholders are {@code {key}}. Rendering
 * is one pass, so a value that contains another placeholder (for example a
 * player typing {@code {clan}}) is written out literally and never expanded.
 */
public final class ChatFormat {
    private static final String VANILLA_NAME = "%1$s";
    private static final String PLAIN_NAME = "%s";

    private ChatFormat() {
    }

    public static String render(String template, Map<String, String> values) {
        if (template == null) {
            return "";
        }
        int length = template.length();
        StringBuilder out = new StringBuilder(length + 32);
        int i = 0;
        while (i < length) {
            char c = template.charAt(i);
            if (c == '{') {
                int end = template.indexOf('}', i + 1);
                if (end > i + 1) {
                    String value = values == null ? null : values.get(template.substring(i + 1, end));
                    if (value != null) {
                        out.append(value);
                        i = end + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** Escapes text for use inside a {@link String#format} template. */
    public static String escapeFormat(String text) {
        return text == null ? "" : text.replace("%", "%%");
    }

    /**
     * Adds {@code tag} in front of the sender name of a chat format that another
     * plugin already set (Vault chat plugins, LuckPerms and similar). The format
     * is extended, never replaced, so their prefixes and suffixes keep working.
     * The tag is escaped here. Returns the format unchanged when it has no name
     * slot.
     */
    public static String insertBeforeName(String format, String tag) {
        if (format == null || tag == null || tag.isEmpty()) {
            return format;
        }
        String escaped = escapeFormat(tag);
        int at = format.indexOf(VANILLA_NAME);
        if (at >= 0) {
            return format.substring(0, at) + escaped + format.substring(at);
        }
        at = format.indexOf(PLAIN_NAME);
        if (at >= 0) {
            return format.substring(0, at) + escaped + format.substring(at);
        }
        return format;
    }
}
