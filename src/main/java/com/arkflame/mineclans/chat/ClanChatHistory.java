package com.arkflame.mineclans.chat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The newest clan chat lines of each clan, kept in memory only (chat-history.yml). A member who joins the server gets
 * the latest lines back. Nothing is written to disk, so a restart clears it, and a disbanded clan is forgotten.
 *
 * <p>Each line keeps its raw parts (sender, role symbol, text), not a rendered string, so every reader can render it in
 * its own language. Pure and thread-safe: any thread may record or read.
 */
public final class ClanChatHistory {

    /** One remembered clan chat line. */
    public static final class Line {
        public final String sender;
        public final String roleSymbol;
        public final String message;
        public final long timeMillis;

        Line(String sender, String roleSymbol, String message, long timeMillis) {
            this.sender = sender == null ? "" : sender;
            this.roleSymbol = roleSymbol == null ? "" : roleSymbol;
            this.message = message;
            this.timeMillis = timeMillis;
        }
    }

    /** Longest text kept per line. A longer message is cut, so memory per clan stays bounded. */
    static final int MAX_MESSAGE_CHARS = 256;

    private final Map<UUID, ArrayDeque<Line>> lines = new HashMap<>();

    /**
     * Remembers one line for {@code clan}, dropping the oldest lines beyond {@code capacity}. Does nothing for a null
     * clan or message, or a capacity below one.
     */
    public synchronized void record(UUID clan, String sender, String roleSymbol, String message, int capacity,
            long nowMillis) {
        if (clan == null || message == null || capacity < 1) {
            return;
        }
        ArrayDeque<Line> deque = lines.computeIfAbsent(clan, id -> new ArrayDeque<>());
        deque.addLast(new Line(sender, roleSymbol, clip(message), nowMillis));
        while (deque.size() > capacity) {
            deque.removeFirst();
        }
    }

    /** The newest {@code count} lines of {@code clan}, oldest first. Empty when there are none. */
    public synchronized List<Line> recent(UUID clan, int count) {
        ArrayDeque<Line> deque = clan == null ? null : lines.get(clan);
        if (deque == null || count < 1) {
            return Collections.emptyList();
        }
        int skip = Math.max(0, deque.size() - count);
        List<Line> newest = new ArrayList<>(deque.size() - skip);
        int index = 0;
        for (Line line : deque) {
            if (index++ >= skip) {
                newest.add(line);
            }
        }
        return newest;
    }

    /** Number of lines kept for {@code clan}. */
    public synchronized int size(UUID clan) {
        ArrayDeque<Line> deque = clan == null ? null : lines.get(clan);
        return deque == null ? 0 : deque.size();
    }

    /** Drops every line of a clan, for example when it disbands. */
    public synchronized void forget(UUID clan) {
        if (clan != null) {
            lines.remove(clan);
        }
    }

    /**
     * How many lines a member gets back: the configured count, never more than the lines kept and never below zero.
     * Pure.
     */
    public static int replayCount(int configured, int capacity) {
        return Math.max(0, Math.min(configured, capacity));
    }

    /** The text, cut to {@link #MAX_MESSAGE_CHARS}. Pure. */
    static String clip(String message) {
        return message.length() <= MAX_MESSAGE_CHARS ? message : message.substring(0, MAX_MESSAGE_CHARS);
    }
}
