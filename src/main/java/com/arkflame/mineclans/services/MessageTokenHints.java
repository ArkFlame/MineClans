package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Finds newer placeholder tokens that a server's own messages.yml lacks. The config merge does not touch messages.yml
 * (it only adds missing keys to the other files), and a custom string is never replaced by the bundled default, so a
 * server that customised {@code features.who.format} never receives a token added later. This class names those tokens
 * and gives one hint per token for the life of the instance.
 */
public final class MessageTokenHints {

    /** A message path that should contain a token, and the token that newer builds put there. */
    static final class Expected {
        final String path;
        final String token;

        Expected(String path, String token) {
            this.path = path;
            this.token = token;
        }
    }

    /** Tokens added after servers could have copied messages.yml. Add new entries here. */
    static final List<Expected> EXPECTED = Collections.unmodifiableList(Arrays.asList(
            new Expected("features.who.format", "%achievement_title%")));

    private final Set<String> given = new HashSet<>();

    /**
     * Returns one hint line for each expected token that the server's value lacks and that has not been hinted before.
     * {@code serverValue} gives the string the server's file sets at a path, or null when the file does not set it: an
     * unset path uses the bundled default, which already has the token, so it gets no hint.
     */
    public synchronized List<String> newHints(Function<String, String> serverValue) {
        List<String> hints = new ArrayList<>();
        for (Expected expected : EXPECTED) {
            String value = serverValue.apply(expected.path);
            if (value == null || value.contains(expected.token)) {
                continue;
            }
            if (given.add(expected.path + " " + expected.token)) {
                hints.add("messages.yml: " + expected.path + " does not show " + expected.token
                        + ". Add it where the value should appear (see lang/en.yml); until then it is not shown.");
            }
        }
        return hints;
    }
}
