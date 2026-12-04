package com.arkflame.mineclans.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Consumer;

/**
 * Callbacks waiting for a BungeeCord {@code GetServer} reply, kept per player. The reply names the player it was sent
 * to, so a reply completes that player's oldest request and never another player's. A request that gets no reply in
 * time is handed back by {@link #expire} so its caller can still continue (with a null server name).
 *
 * <p>Thread-safe. Holds no Bukkit objects, so it is tested without a server.
 */
public final class PendingServerReplies {

    private static final class Pending {
        final Consumer<String> callback;
        final long askedAt;

        Pending(Consumer<String> callback, long askedAt) {
            this.callback = callback;
            this.askedAt = askedAt;
        }
    }

    private final long timeoutMillis;
    private final Map<UUID, ConcurrentLinkedDeque<Pending>> byPlayer = new ConcurrentHashMap<>();

    public PendingServerReplies(long timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    /** Records that {@code player} asked for their server at {@code nowMillis}. */
    public void ask(UUID player, Consumer<String> callback, long nowMillis) {
        // The add runs inside compute: answer() can remove an emptied queue from the map under the same key lock, and
        // an add on a queue fetched before that removal would be lost (its callback never runs, never expires).
        byPlayer.compute(player, (id, queue) -> {
            ConcurrentLinkedDeque<Pending> target = queue == null ? new ConcurrentLinkedDeque<>() : queue;
            target.add(new Pending(callback, nowMillis));
            return target;
        });
    }

    /** Removes and returns the oldest request of {@code player}, or null when none is waiting. */
    public Consumer<String> answer(UUID player) {
        ConcurrentLinkedDeque<Pending> queue = byPlayer.get(player);
        if (queue == null) {
            return null;
        }
        Pending next = queue.pollFirst();
        byPlayer.computeIfPresent(player, (id, remaining) -> remaining.isEmpty() ? null : remaining);
        return next == null ? null : next.callback;
    }

    /** Removes every request asked at or before {@code nowMillis - timeoutMillis} and returns their callbacks. */
    public List<Consumer<String>> expire(long nowMillis) {
        List<Consumer<String>> expired = new ArrayList<>();
        long cutoff = nowMillis - timeoutMillis;
        for (UUID player : byPlayer.keySet()) {
            ConcurrentLinkedDeque<Pending> queue = byPlayer.get(player);
            if (queue == null) {
                continue;
            }
            for (Pending pending : queue) {
                if (pending.askedAt <= cutoff && queue.remove(pending)) {
                    expired.add(pending.callback);
                }
            }
            byPlayer.computeIfPresent(player, (id, remaining) -> remaining.isEmpty() ? null : remaining);
        }
        return expired;
    }

    /** Number of requests still waiting, for every player. */
    public int size() {
        int total = 0;
        for (ConcurrentLinkedDeque<Pending> queue : byPlayer.values()) {
            total += queue.size();
        }
        return total;
    }
}
