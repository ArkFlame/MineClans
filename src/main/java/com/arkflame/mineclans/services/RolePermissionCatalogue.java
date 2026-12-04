package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Turns the raw {@code permissions} list of roles.yml into the canonical names that the set, check and editor paths
 * compare against. The normalisation runs once per loaded configuration object: the same list instance is answered
 * from the last result, and a changed list is normalised again. The one-time warning fires on the first list that
 * needed changes and never repeats, so a reload with the same mistake stays quiet.
 */
public final class RolePermissionCatalogue {

    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile Object lastSource;
    private volatile List<String> lastNames = Collections.emptyList();
    private volatile boolean resolvedOnce;

    /**
     * Resolves the configured permission names.
     *
     * @param raw the value read from the configuration; {@code null} means the key is missing
     * @param fallback the names used when {@code raw} is null
     * @param warn receives one message the first time a configured list had to be changed
     * @return the canonical names: trimmed, lower-cased, without blanks, duplicates or non-string entries
     */
    public synchronized List<String> resolve(Object raw, List<String> fallback, Consumer<String> warn) {
        if (raw == null) {
            return fallback;
        }
        if (resolvedOnce && raw == lastSource) {
            return lastNames;
        }
        List<String> names = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        boolean changed = false;
        if (raw instanceof List) {
            for (Object entry : (List<?>) raw) {
                if (!(entry instanceof String)) {
                    changed = true;
                    continue;
                }
                String text = (String) entry;
                String canonical = RolePermissionRules.normalise(text);
                if (canonical == null || !text.equals(canonical)) {
                    changed = true;
                }
                if (canonical != null && seen.add(canonical)) {
                    names.add(canonical);
                } else if (canonical != null) {
                    changed = true;
                }
            }
        } else {
            changed = true;
        }
        if (changed && warned.compareAndSet(false, true) && warn != null) {
            warn.accept("roles.yml permissions were normalised (lower-case, trimmed, no blanks or duplicates): "
                    + names + ". Write the names in lower case to silence this.");
        }
        List<String> result = Collections.unmodifiableList(names);
        lastSource = raw;
        lastNames = result;
        resolvedOnce = true;
        return result;
    }
}
