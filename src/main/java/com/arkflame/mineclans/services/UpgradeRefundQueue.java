package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pending upgrade refunds. A refund is written to the store first, then claimed for one delivery,
 * and removed from the store only after it was delivered. A claim is held until it is settled, so the
 * same refund is never paid twice by overlapping joins. If the store is unavailable the refund is kept
 * in memory so it is still paid out this session.
 *
 * <p>The class does no I/O of its own and never touches a player, which keeps the rules unit testable.
 */
public final class UpgradeRefundQueue {

    /** Durable storage for refunds; implementations run on the database thread. */
    public interface Store {
        void insert(UpgradeRefund refund);

        List<UpgradeRefund> pendingFor(UUID playerId);

        void delete(UpgradeRefund refund);
    }

    private final Store store;
    private final Set<String> claimed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<UpgradeRefund>> unsaved = new ConcurrentHashMap<>();

    public UpgradeRefundQueue(Store store) {
        this.store = store;
    }

    /**
     * Stores a refund. Returns false when storage failed; the refund then lives in memory only and is
     * still returned by {@link #claim(UUID)} until it is settled.
     */
    public boolean add(UpgradeRefund refund) {
        try {
            store.insert(refund);
            return true;
        } catch (RuntimeException error) {
            unsaved.computeIfAbsent(refund.playerId, key -> new CopyOnWriteArrayList<>()).add(refund);
            return false;
        }
    }

    /**
     * Returns the player's refunds that no other delivery currently holds, and holds them until
     * {@link #settle(UpgradeRefund, boolean)} is called for each.
     */
    public List<UpgradeRefund> claim(UUID playerId) {
        List<UpgradeRefund> pending = new ArrayList<>(store.pendingFor(playerId));
        List<UpgradeRefund> memory = unsaved.get(playerId);
        if (memory != null) pending.addAll(memory);
        List<UpgradeRefund> claimedNow = new ArrayList<>();
        for (UpgradeRefund refund : pending) {
            if (claimed.add(refund.id)) claimedNow.add(refund);
        }
        return claimedNow;
    }

    /**
     * Finishes one claimed refund. A delivered refund is removed from the store; an undelivered one is
     * released so a later join can pay it. If removal fails the refund stays claimed for this session,
     * so it is not paid twice, and the exception reaches the caller to be logged.
     */
    public void settle(UpgradeRefund refund, boolean delivered) {
        if (!delivered) {
            claimed.remove(refund.id);
            return;
        }
        List<UpgradeRefund> memory = unsaved.get(refund.playerId);
        if (memory != null) {
            memory.removeIf(entry -> entry.id.equals(refund.id));
            if (memory.isEmpty()) unsaved.remove(refund.playerId, memory);
        }
        store.delete(refund);
        claimed.remove(refund.id);
    }
}
