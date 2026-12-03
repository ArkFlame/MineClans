package com.arkflame.mineclans.services;

import java.util.Locale;

import com.arkflame.mineclans.utils.ColorUtil;
import com.arkflame.mineclans.utils.FactionNamingUtil;

/**
 * Pure rules for the short clan tag shown in chat and placeholders. The length limits come
 * from tag.yml; letters and digits and the blacklist are shared with clan names, and colour
 * handling follows {@link ColorUtil} (colour codes are stored only for {@code mineclans.color}).
 */
public final class ClanTagRules {
    public static final int DEFAULT_MIN_LENGTH = 2;
    public static final int DEFAULT_MAX_LENGTH = 5;

    /** Why a candidate tag was refused, or {@link #NONE} when it is accepted. */
    public enum Problem { NONE, EMPTY, TOO_SHORT, TOO_LONG, BAD_CHARACTERS, BLACKLISTED }

    private ClanTagRules() {
    }

    /** The text stored for a candidate: sanitised raw when colour is allowed, visible text otherwise. */
    public static String store(String raw, boolean allowColor) {
        String stored = ColorUtil.storable(raw, allowColor);
        return stored == null ? "" : stored;
    }

    /** Checks a candidate tag against the length, character and blacklist rules. */
    public static Problem problem(String raw, boolean allowColor, int min, int max) {
        String stored = store(raw, allowColor);
        if (stored.length() > ColorUtil.MAX_RAW_LENGTH) {
            return Problem.TOO_LONG;
        }
        String visible = ColorUtil.strip(stored);
        if (visible == null || visible.trim().isEmpty()) {
            return Problem.EMPTY;
        }
        int length = visible.codePointCount(0, visible.length());
        if (length < min) {
            return Problem.TOO_SHORT;
        }
        if (length > max) {
            return Problem.TOO_LONG;
        }
        if (!FactionNamingUtil.hasValidCharacters(visible)) {
            return Problem.BAD_CHARACTERS;
        }
        if (FactionNamingUtil.isBlacklisted(visible)) {
            return Problem.BLACKLISTED;
        }
        return Problem.NONE;
    }

    /** Key used for the case-insensitive uniqueness check: the visible text, lower-cased. */
    public static String uniqueKey(String stored) {
        String visible = ColorUtil.strip(stored);
        return visible == null ? "" : visible.trim().toLowerCase(Locale.ROOT);
    }
}
