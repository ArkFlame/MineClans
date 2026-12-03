package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pending upgrade refunds, paid at most once.
 *
 * <p>Delivery removes the stored row before any money or item moves ({@link #claimForDelivery(UUID)}). A
 * crash after the removal but before the payout loses that one refund, which is the chosen trade-off: a
 * refund is never paid twice. A failed payout puts the refund back with {@link #settle(UpgradeRefund, boolean)}
 * so a later join pays it. If the store is unavailable the refund is kept in memory, so it is still paid
 * out this session and {@link #persistUnsaved()} retries the write during shutdown.
 *
 * <p>The class does no I/O of its own beyond the {@link Store} and never touches a player, which keeps the rules
 * unit testable.
 */
public final class UpgradeRefundQueue {

    /** Durable storage for refunds; implementations run on the database thread. */
    public interface Store {
        void insert(UpgradeRefund refund);

        List<UpgradeRefund> pendingFor(UUID playerId);

        void delete(UpgradeRefund refund);
    }

    private final Store store;
    /** Refund ids currently held by a delivery or a write; guarded by the set itself. */
    private final Set<String> claimed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<UpgradeRefund>> unsaved = new ConcurrentHashMap<>();

    public UpgradeRefundQueue(Store store) {
        this.store = store;
    }

    /**
     * Stores a refund. Returns false when storage failed; the refund then lives in memory only and is
     * still returned by {@link #claimForDelivery(UUID)} until it is paid.
     */
    public boolean add(UpgradeRefund refund) {
        try {
            store.insert(refund);
            return true;
        } catch (RuntimeException error) {
            remember(refund);
            return false;
        }
    }

    /**
     * Claims the player's refunds that no other delivery holds and removes each stored row before returning it,
     * so the caller pays exactly the refunds returned here. A refund whose row cannot be removed is released
     * and left for a later join; it is not returned, so it is not paid now.
     */
    public List<UpgradeRefund> claimForDelivery(UUID playerId) {
        List<UpgradeRefund> pending = new ArrayList<>(store.pendingFor(playerId));
        List<UpgradeRefund> memory = unsaved.get(playerId);
        if (memory != null) pending.addAll(memory);
        List<UpgradeRefund> taken = new ArrayList<>();
        for (UpgradeRefund refund : pending) {
            if (!claimed.add(refund.id)) continue;
            try {
                store.delete(refund);
            } catch (RuntimeException error) {
                claimed.remove(refund.id);
                continue;
            }
            forget(refund);
            taken.add(refund);
        }
        return taken;
    }

    /**
     * Finishes one delivery. A delivered refund is already gone from the store, so only the claim is released.
     * An undelivered refund is written back so a later join can pay it; when the write fails it is kept in
     * memory for this session. Either way the claim is released.
     */
    public void settle(UpgradeRefund refund, boolean delivered) {
        try {
            if (delivered) return;
            try {
                store.insert(refund);
            } catch (RuntimeException error) {
                remember(refund);
                throw error;
            }
        } finally {
            claimed.remove(refund.id);
        }
    }

    /**
     * Retries the write for refunds that are only in memory. Refunds currently claimed are skipped.
     *
     * @return how many refunds are still memory-only afterwards
     */
    public int persistUnsaved() {
        int remaining = 0;
        for (List<UpgradeRefund> list : unsaved.values()) {
            for (UpgradeRefund refund : new ArrayList<>(list)) {
                if (claimed.contains(refund.id)) {
                    remaining++;
                    continue;
                }
                try {
                    store.insert(refund);
                    forget(refund);
                } catch (RuntimeException error) {
                    remaining++;
                }
            }
        }
        return remaining;
    }

    private void remember(UpgradeRefund refund) {
        unsaved.computeIfAbsent(refund.playerId, key -> new CopyOnWriteArrayList<>()).add(refund);
    }

    private void forget(UpgradeRefund refund) {
        List<UpgradeRefund> memory = unsaved.get(refund.playerId);
        if (memory == null) return;
        memory.removeIf(entry -> entry.id.equals(refund.id));
        if (memory.isEmpty()) unsaved.remove(refund.playerId, memory);
    }
}
