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
 *
 * <p>Model (chat.yml, {@code command-alias}):
 * <ul>
 * <li>{@code mode: smart} (default): a first word that names a real subcommand, alias or feature runs it. Any other
 * word is clan chat.</li>
 * <li>{@code mode: allow-list}: only the words on {@code allow-list} run a subcommand (the older model).</li>
 * <li>{@code allow-list}: optional. In smart mode a list restricts the words that run; when absent every known word
 * runs. In allow-list mode an absent list means {@link #DEFAULT_ALLOW_LIST}.</li>
 * <li>{@code block-list}: words that are always clan chat, whatever the mode.</li>
 * <li>Collision: {@code /c chat <text>} sends {@code <text>} to clan chat, so {@code /c chat create} says "create" in
 * chat. {@code /c chat} alone, or {@code /c chat f|a|t|public}, keeps the channel switch.</li>
 * </ul>
 */
final class ChatAliasRules {
    /** Words that run as commands in allow-list mode when chat.yml has no allow-list. */
    static final List<String> DEFAULT_ALLOW_LIST = Collections.unmodifiableList(Arrays.asList(
            "help", "info", "who", "list", "top", "chat", "seen", "motd", "home", "bank", "upgrades", "perks",
            "claims", "map", "invites"));

    /** The channel words that {@code /c chat} accepts as a channel switch rather than chat text. */
    static final Set<String> CHANNEL_WORDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "f", "a", "t", "public")));

    /** How the first word after {@code /c} is decided. */
    enum Mode {
        /** Known subcommand runs, anything else is chat. The default. */
        SMART,
        /** Only allow-listed words run, anything else is chat. */
        ALLOW_LIST;

        /** Reads the {@code mode} value. Anything other than allow-list (case and dashes ignored) is smart. */
        static Mode parse(Object configured) {
            if (configured == null) {
                return SMART;
            }
            String text = String.valueOf(configured).trim().toLowerCase(Locale.ROOT).replace("_", "-");
            return "allow-list".equals(text) || "allowlist".equals(text) ? ALLOW_LIST : SMART;
        }
    }

    private ChatAliasRules() {
    }

    /**
     * The allow-list from chat.yml. Returns {@code null} when the key is absent or not a list, so the mode decides.
     * An empty list allows nothing. Entries are trimmed and lower-cased, and blank entries are dropped.
     */
    static Set<String> allowList(Object configured) {
        if (!(configured instanceof List)) {
            return null;
        }
        return wordSet((List<?>) configured);
    }

    /** The block-list from chat.yml. Absent or not a list gives an empty set. */
    static Set<String> blockList(Object configured) {
        if (!(configured instanceof List)) {
            return Collections.emptySet();
        }
        return wordSet((List<?>) configured);
    }

    private static Set<String> wordSet(Collection<?> source) {
        Set<String> words = new LinkedHashSet<>();
        for (Object entry : source) {
            if (entry == null) {
                continue;
            }
            String word = String.valueOf(entry).trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    /**
     * Whether {@code /c chat <rest>} is the escape that sends {@code rest} to clan chat. {@code rest} is the second word
     * typed, or {@code null} when there is none. Channel words keep the channel switch.
     */
    static boolean isChatEscape(String word, String rest) {
        return rest != null && "chat".equalsIgnoreCase(word) && !CHANNEL_WORDS.contains(rest.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether {@code /c <word> [rest]} runs the subcommand instead of sending the line to clan chat.
     *
     * @param enabled   the {@code enabled} switch; false sends every line to chat
     * @param mode      smart or allow-list
     * @param allowed   the allow-list, or {@code null} when the key is absent
     * @param blocked   the block-list, never {@code null}
     * @param word      the first word after {@code /c}
     * @param known     whether the word names a real subcommand, alias or feature
     * @param rest      the second word, or {@code null} when none was typed
     * @param takesArguments whether that subcommand takes arguments; a no-argument command with extra words is chat
     */
    static boolean dispatches(boolean enabled, Mode mode, Set<String> allowed, Set<String> blocked, String word,
            boolean known, String rest, boolean takesArguments) {
        if (!enabled || word == null || !known) {
            return false;
        }
        String lower = word.toLowerCase(Locale.ROOT);
        if (blocked.contains(lower) || isChatEscape(word, rest)) {
            return false;
        }
        Set<String> limit = allowed;
        if (limit == null && mode == Mode.ALLOW_LIST) {
            limit = defaultAllowList();
        }
        if (limit != null && !limit.contains(lower)) {
            return false;
        }
        return rest == null || takesArguments;
    }

    private static Set<String> defaultAllowList() {
        return DEFAULT_ALLOW_LIST_SET;
    }

    private static final Set<String> DEFAULT_ALLOW_LIST_SET = Collections.unmodifiableSet(
            new LinkedHashSet<>(DEFAULT_ALLOW_LIST));
}
