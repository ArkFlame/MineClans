package com.arkflame.mineclans.utils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Modern material names that older servers do not know, mapped to the name they used. Bundled defaults use
 * the modern name (for example RED_BED, added in 1.12); on 1.8 to 1.11 the lookup retries with the legacy
 * name so the item is still usable instead of silently disappearing.
 *
 * <p>No Bukkit types here: the lookup is a function parameter, so it runs in host tests.
 */
public final class MaterialFallbacks {
    private static final Map<String, String> LEGACY_NAMES;

    static {
        Map<String, String> names = new HashMap<>();
        names.put("RED_BED", "BED");
        LEGACY_NAMES = Collections.unmodifiableMap(names);
    }

    private MaterialFallbacks() {
    }

    /** The legacy name for a modern one, or null when there is none. */
    public static String fallbackFor(String name) {
        if (name == null) {
            return null;
        }
        return LEGACY_NAMES.get(name.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * Looks up {@code name} with {@code lookup}, then its legacy fallback. Returns null when neither
     * resolves. Never throws for null or blank input.
     */
    public static <T> T lookup(String name, Function<String, T> lookup) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        T found = lookup.apply(name.trim().toUpperCase(Locale.ROOT));
        if (found == null) {
            String legacy = fallbackFor(name);
            if (legacy != null) {
                found = lookup.apply(legacy);
            }
        }
        return found;
    }
}
