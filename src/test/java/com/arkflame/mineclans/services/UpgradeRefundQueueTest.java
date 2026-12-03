package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.services.UpgradeRefund.Funds;

public class UpgradeRefundQueueTest {
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID clan = UUID.randomUUID();

    /** In-memory stand-in for the database table, with switches to simulate failures. */
    private static final class FakeStore implements UpgradeRefundQueue.Store {
        final Map<String, UpgradeRefund> rows = new HashMap<>();
        boolean failInsert;
        boolean failDelete;

        @Override
        public void insert(UpgradeRefund refund) {
            if (failInsert) throw new IllegalStateException("insert failed");
            rows.put(refund.id, refund);
        }

        @Override
        public List<UpgradeRefund> pendingFor(UUID playerId) {
            List<UpgradeRefund> pending = new ArrayList<>();
            for (UpgradeRefund refund : rows.values()) {
                if (refund.playerId.equals(playerId)) pending.add(refund);
            }
            return pending;
        }

        @Override
        public void delete(UpgradeRefund refund) {
            if (failDelete) throw new IllegalStateException("delete failed");
            rows.remove(refund.id);
        }
    }

    private UpgradeRefund refundFor(UUID player, double money) {
        return UpgradeRefund.create(player, clan, Funds.WALLET, money, "items: []");
    }

    @Test
    public void storedRefundIsPaidOnceAndThenRemoved() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        UpgradeRefund refund = refundFor(alice, 500);

        assertTrue(queue.add(refund));
        assertEquals(1, store.rows.size());

        List<UpgradeRefund> claimed = queue.claim(alice);
        assertEquals(1, claimed.size());
        assertEquals(refund.id, claimed.get(0).id);
        queue.settle(claimed.get(0), true);

        assertTrue(store.rows.isEmpty());
        assertTrue(queue.claim(alice).isEmpty());
    }

    @Test
    public void undeliveredRefundStaysStoredAndIsReleasedForTheNextJoin() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 500));

        UpgradeRefund first = queue.claim(alice).get(0);
        queue.settle(first, false);

        assertEquals(1, store.rows.size());
        assertEquals(first.id, queue.claim(alice).get(0).id);
    }

    @Test
    public void overlappingJoinsNeverHoldTheSameRefundTwice() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 500));

        assertEquals(1, queue.claim(alice).size());
        assertTrue("a refund held by one delivery is not handed out again", queue.claim(alice).isEmpty());
    }

    @Test
    public void refundsFollowTheirPlayerOnly() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 100));
        queue.add(refundFor(bob, 200));

        List<UpgradeRefund> forAlice = queue.claim(alice);
        assertEquals(1, forAlice.size());
        assertEquals(alice, forAlice.get(0).playerId);
        assertEquals(1, queue.claim(bob).size());
    }

    @Test
    public void unstorableRefundIsKeptInMemoryUntilPaid() {
        FakeStore store = new FakeStore();
        store.failInsert = true;
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);

        assertFalse(queue.add(refundFor(alice, 75)));
        assertTrue(store.rows.isEmpty());

        UpgradeRefund claimed = queue.claim(alice).get(0);
        queue.settle(claimed, false);
        List<UpgradeRefund> again = queue.claim(alice);
        assertEquals("an undelivered memory refund is still owed", 1, again.size());

        queue.settle(again.get(0), true);
        assertTrue("delivered memory refunds are forgotten", queue.claim(alice).isEmpty());
    }

    @Test
    public void failedRowDeletionKeepsTheRefundClaimedForThisSession() {
        FakeStore store = new FakeStore();
        store.failDelete = true;
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 300));
        UpgradeRefund claimed = queue.claim(alice).get(0);

        assertThrows(IllegalStateException.class, () -> queue.settle(claimed, true));

        assertTrue("paid refunds whose row survived must not be paid again this session",
                queue.claim(alice).isEmpty());
    }
}
