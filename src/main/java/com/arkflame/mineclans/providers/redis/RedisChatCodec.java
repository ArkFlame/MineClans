package com.arkflame.mineclans.providers.redis;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Wire helpers for clan chat bodies sent over the Redis bridge.
 *
 * <p>Updates are colon separated, so any body that may contain a colon (chat lines always do) is
 * Base64 encoded. Base64 never produces a colon, so the body stays one field. Older servers only
 * understand the plain {@code sendFactionMessage} / {@code sendAllianceMessage} actions; the truce
 * actions are new and an older server ignores them.
 */
public final class RedisChatCodec {
    /** Plain truce line for truced clans on other servers. Body is Base64. */
    public static final String ACTION_TRUCE = "sendTruceMessage";
    /** Localized truce line. Fields: sender name, then Base64 body. */
    public static final String ACTION_LOCALIZED_TRUCE = "sendLocalizedTruceChat";
    /** Localized clan or alliance line. Fields: sender name, alliance flag, then Base64 body. */
    public static final String ACTION_LOCALIZED = "sendLocalizedChat";

    private RedisChatCodec() {
    }

    public static String encodeBody(String text) {
        return Base64.getEncoder().encodeToString((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes a body written by {@link #encodeBody}.
     *
     * @throws IllegalArgumentException when the field is not valid Base64
     */
    public static String decodeBody(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    /**
     * Joins the fields from {@code start} on with colons. Used for plain bodies that an older server
     * wrote unencoded: their chat text can contain colons, which a plain split would cut off.
     */
    public static String joinFrom(String[] fields, int start) {
        StringBuilder out = new StringBuilder();
        for (int i = start; i < fields.length; i++) {
            if (i > start) {
                out.append(':');
            }
            out.append(fields[i]);
        }
        return out.toString();
    }
}
