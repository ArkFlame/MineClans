package com.arkflame.mineclans.commands;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure rules for the {@code /c} shortcut: which first word after {@code /c} runs a subcommand and which is clan chat.
 * Only the short {@code /c} label uses these rules. {@code /f} and the other labels keep dispatching every word.
 * No server types, so the rules run in plain unit tests.
 */
final class ChatAliasRules {
    /** Words that run as commands after {@code /c} when the allow-list has no value in chat.yml. */
    static final List<String> DEFAULT_ALLOW_LIST = Collections.unmodifiableList(Arrays.asList(
            "help", "info", "who", "list", "top", "chat", "seen", "motd", "home", "bank", "upgrades", "perks",
            "claims", "map", "invites"));

    private ChatAliasRules() {
    }

    /**
     * The allow-list from chat.yml. A missing or non-list value gives {@link #DEFAULT_ALLOW_LIST}; an empty list allows
     * nothing. Entries are trimmed and lower-cased, and blank entries are dropped.
     */
    static Set<String> allowList(Object configured) {
        Collection<?> source = configured instanceof List ? (List<?>) configured : DEFAULT_ALLOW_LIST;
        Set<String> allowed = new LinkedHashSet<>();
        for (Object entry : source) {
            if (entry == null) {
                continue;
            }
            String word = String.valueOf(entry).trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty()) {
                allowed.add(word);
            }
        }
        return allowed;
    }

    /**
     * Whether {@code /c <word>} runs the subcommand instead of sending the line to clan chat. It does only when the
     * switch is on, the word is on the allow-list and names a real subcommand, and either the word is typed alone or
     * the subcommand takes arguments. Every other first word is chat.
     */
    static boolean dispatches(boolean enabled, Set<String> allowed, String word, boolean known, boolean hasRest,
            boolean takesArguments) {
        if (!enabled || word == null || !known) {
            return false;
        }
        return allowed.contains(word.toLowerCase(Locale.ROOT)) && (!hasRest || takesArguments);
    }
}
