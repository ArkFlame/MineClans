package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure rules for the clan ban list (/f bans and the unban tab completion). No Bukkit or database calls. A ban is a
 * feature row of the clan (feature "bans", key = player UUID, value = the name the leader typed).
 */
final class ClanBanRules {

    private ClanBanRules() {
    }

    /** Banned names, sorted case-insensitively. A row with no name is skipped. */
    static List<String> names(Map<String, String> bans) {
        List<String> names = new ArrayList<>();
        for (String name : bans.values()) {
            if (name != null && !name.isEmpty()) {
                names.add(name);
            }
        }
        Collections.sort(names, Comparator.comparing(s -> s.toLowerCase(Locale.ROOT)));
        return names;
    }

    /** How many pages a list of this size takes. An empty list still has one page. */
    static int pageCount(int size, int perPage) {
        if (size <= 0 || perPage <= 0) {
            return 1;
        }
        return (size + perPage - 1) / perPage;
    }

    /** A requested page brought into 1..pages. */
    static int clampPage(int requested, int pages) {
        return Math.max(1, Math.min(requested, Math.max(1, pages)));
    }

    /** The names on one page (1-based). A page past the end is empty. */
    static List<String> page(List<String> names, int page, int perPage) {
        int from = Math.max(0, (page - 1) * perPage);
        int to = Math.min(names.size(), from + perPage);
        if (from >= to) {
            return new ArrayList<>();
        }
        return new ArrayList<>(names.subList(from, to));
    }

    /** Cached banned names that start with the typed text. Never reads a database. */
    static List<String> completions(Collection<String> cached, String typed) {
        return JoinRequestRules.namesStartingWith(cached, typed);
    }
}
