package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
    public void rowIsRemovedBeforeThePayoutAndDeliveredRefundIsNotPaidAgain() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        UpgradeRefund refund = refundFor(alice, 500);
        assertTrue(queue.add(refund));

        List<UpgradeRefund> taken = queue.claimForDelivery(alice);

        assertEquals(1, taken.size());
        assertEquals(refund.id, taken.get(0).id);
        assertTrue("the row is gone before money moves", store.rows.isEmpty());
        queue.settle(taken.get(0), true);
        assertTrue(queue.claimForDelivery(alice).isEmpty());
    }

    @Test
    public void undeliveredRefundIsWrittenBackAndPaidAtTheNextJoin() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 500));

        UpgradeRefund first = queue.claimForDelivery(alice).get(0);
        assertTrue(store.rows.isEmpty());
        queue.settle(first, false);

        assertEquals(1, store.rows.size());
        assertEquals(first.id, queue.claimForDelivery(alice).get(0).id);
    }

    @Test
    public void overlappingJoinsNeverHoldTheSameRefundTwice() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 500));

        assertEquals(1, queue.claimForDelivery(alice).size());
        assertTrue("a refund held by one delivery is not handed out again",
                queue.claimForDelivery(alice).isEmpty());
    }

    @Test
    public void refundsFollowTheirPlayerOnly() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 100));
        queue.add(refundFor(bob, 200));

        List<UpgradeRefund> forAlice = queue.claimForDelivery(alice);
        assertEquals(1, forAlice.size());
        assertEquals(alice, forAlice.get(0).playerId);
        assertEquals(1, queue.claimForDelivery(bob).size());
    }

    @Test
    public void unstorableRefundIsKeptInMemoryUntilPaid() {
        FakeStore store = new FakeStore();
        store.failInsert = true;
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);

        assertFalse(queue.add(refundFor(alice, 75)));
        assertTrue(store.rows.isEmpty());

        UpgradeRefund taken = queue.claimForDelivery(alice).get(0);
        try {
            queue.settle(taken, false);
            org.junit.Assert.fail("a failed write-back must reach the caller");
        } catch (IllegalStateException expected) {
            // the refund stays in memory for this session
        }
        List<UpgradeRefund> again = queue.claimForDelivery(alice);
        assertEquals("an undelivered memory refund is still owed", 1, again.size());

        queue.settle(again.get(0), true);
        assertTrue("delivered memory refunds are forgotten", queue.claimForDelivery(alice).isEmpty());
    }

    @Test
    public void failedRowRemovalPaysNothingAndKeepsTheRefundForALaterJoin() {
        FakeStore store = new FakeStore();
        store.failDelete = true;
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 300));

        assertTrue("no payout when the row cannot be removed", queue.claimForDelivery(alice).isEmpty());
        assertEquals(1, store.rows.size());

        store.failDelete = false;
        assertEquals(1, queue.claimForDelivery(alice).size());
    }

    @Test
    public void restartAfterDeliveryDoesNotPayTheRefundAgain() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue beforeRestart = new UpgradeRefundQueue(store);
        beforeRestart.add(refundFor(alice, 900));
        UpgradeRefund paid = beforeRestart.claimForDelivery(alice).get(0);
        beforeRestart.settle(paid, true);

        UpgradeRefundQueue afterRestart = new UpgradeRefundQueue(store);
        assertTrue(afterRestart.claimForDelivery(alice).isEmpty());
    }

    @Test
    public void failedWriteBackOfAnUndeliveredRefundStillPaysItThisSession() {
        FakeStore store = new FakeStore();
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 40));
        UpgradeRefund taken = queue.claimForDelivery(alice).get(0);

        store.failInsert = true;
        assertThrows(() -> queue.settle(taken, false));

        assertEquals(taken.id, queue.claimForDelivery(alice).get(0).id);
    }

    @Test
    public void persistUnsavedRetriesMemoryOnlyRefunds() {
        FakeStore store = new FakeStore();
        store.failInsert = true;
        UpgradeRefundQueue queue = new UpgradeRefundQueue(store);
        queue.add(refundFor(alice, 10));

        assertEquals(1, queue.persistUnsaved());

        store.failInsert = false;
        assertEquals(0, queue.persistUnsaved());
        assertEquals(1, store.rows.size());
    }

    private static void assertThrows(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("expected IllegalStateException");
    }
}
