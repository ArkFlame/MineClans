package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.redis.FactionMessageSub;

public class FactionManagerTest {
    @Test
    public void creationAndRenameShareNameRulesAndCannotReplaceAnotherFaction() {
        FactionManager manager = new FactionManager(null, () -> true);
        UUID owner = UUID.randomUUID();
        for (String name : new String[] {null, "ab", "123456789", "a-b", "OWNER"}) {
            assertThrows(IllegalArgumentException.class, () -> manager.createFaction(owner, name));
        }
        Faction original = manager.createFaction(owner, "Silver");
        Faction other = manager.createFaction(owner, "Gold");
        assertNull(manager.createFaction(owner, "sILVER"));
        assertThrows(IllegalArgumentException.class, () -> manager.updateFactionName(other.getId(), "123456789"));
        manager.updateFactionName(other.getId(), "SILVER");
        assertEquals(original, manager.getFactionIfCached("silver"));
        assertEquals(other, manager.getFactionIfCached("gold"));
    }

    @Test
    public void unloadedFactionIsIndexedByIdOnlyUntilItsNameIsKnown() {
        FactionManager manager = new FactionManager(null, () -> true);
        UUID id = UUID.randomUUID();
        Faction unloaded = new Faction(id);
        manager.cache(unloaded);

        assertSame(unloaded, manager.getFactionIfCached(id));
        assertNull(manager.getFactionIfCached("Loading"));
        assertNull(manager.getFactionIfCached("loading"));

        unloaded.setName("Silver");
        manager.cache(unloaded);
        assertSame(unloaded, manager.getFactionIfCached("silver"));
        assertNull(manager.getFactionIfCached("loading"));
    }

    /** Renaming a clan to another case of its own name is not a collision with another clan. */
    @Test
    public void aClanCanBeRenamedToADifferentCaseOfItsOwnName() {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction silver = manager.createFaction(UUID.randomUUID(), "silver");
        Faction gold = manager.createFaction(UUID.randomUUID(), "Gold");

        assertTrue(manager.updateFactionName(silver.getId(), "Silver"));
        assertEquals("Silver", silver.getDisplayName());
        assertSame(silver, manager.getFactionIfCached("silver"));

        assertTrue(manager.updateFactionName(silver.getId(), "SILVER"));
        assertEquals("SILVER", silver.getDisplayName());
        assertSame(silver, manager.getFactionIfCached("SILVER"));

        assertFalse("another clan's name is still taken in any case",
                manager.updateFactionName(silver.getId(), "gOLD"));
        assertSame(gold, manager.getFactionIfCached("gold"));
    }

    @Test
    public void renamingAnUnloadedFactionDoesNotRemoveAnyLoadingEntry() {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction other = manager.createFaction(UUID.randomUUID(), "Gold");
        Faction unloaded = new Faction(UUID.randomUUID());
        manager.cache(unloaded);

        assertTrue(manager.updateFactionName(unloaded.getId(), "Silver"));
        assertSame(unloaded, manager.getFactionIfCached("silver"));
        assertSame(other, manager.getFactionIfCached("gold"));
        assertNull(manager.getFactionIfCached("loading"));
    }

    @Test
    public void disbandingAnUnloadedFactionLeavesNamedEntriesAlone() {
        FactionManager manager = new FactionManager(null, () -> true);
        Faction named = manager.createFaction(UUID.randomUUID(), "Silver");
        Faction unloaded = new Faction(UUID.randomUUID());
        manager.cache(unloaded);

        manager.disbandFaction(unloaded.getId());
        assertNull(manager.getFactionIfCached(unloaded.getId()));
        assertSame(named, manager.getFactionIfCached("silver"));
    }

    @Test
    public void nonFinitePowerDoesNotCorruptPlayerPower() {
        FactionPlayer player = new FactionPlayer(UUID.randomUUID());
        double original = player.getPower();
        assertFalse(player.setPower(Double.NaN));
        assertFalse(player.setPower(Double.POSITIVE_INFINITY));
        assertEquals(original, player.getPower(), 0);
    }

    @Test
    public void renameAndClearKeepBothIndexesConsistentInTurkishLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(new Locale("tr", "TR"));
        try {
            FactionManager manager = new FactionManager(null, () -> true);
            Faction faction = manager.createFaction(UUID.randomUUID(), "IRON");
            assertEquals(faction, manager.getFactionIfCached("iron"));
            manager.updateFactionName(faction.getId(), "Silver");
            assertNull(manager.getFactionIfCached("IRON"));
            assertEquals(faction, manager.getFactionIfCached("SILVER"));
            manager.clearFactions();
            assertNull(manager.getFactionIfCached("silver"));
            assertNull(manager.getFactionIfCached(faction.getId()));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void bankRejectsInvalidAmountsOverdraftsAndOverflow() {
        FactionManager manager = new FactionManager(null, () -> true);
        UUID id = manager.createFaction(UUID.randomUUID(), "Silver").getId();
        for (double invalid : new double[] {-1, 0, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertFalse(manager.deposit(id, invalid));
            assertFalse(manager.withdraw(id, invalid));
        }
        assertFalse(manager.withdraw(id, 1));
        assertTrue(manager.deposit(id, Double.MAX_VALUE));
        assertFalse(manager.deposit(id, Double.MAX_VALUE));
        assertEquals(Double.MAX_VALUE, manager.getFactionBalance("silver"), 0);
    }

    @Test
    public void remoteBankUpdatesCannotReverseADepositOrWithdrawalWithANegativeAmount() {
        FactionManager manager = new FactionManager(null, () -> true);
        UUID id = manager.createFaction(UUID.randomUUID(), "Silver").getId();
        assertTrue(manager.deposit(id, 10));
        FactionMessageSub subscriber = new FactionMessageSub(manager, null, "bank", "local",
                Logger.getLogger("MineClansTest"));
        subscriber.onMessage("bank", "remote:faction:withdraw:" + id + ":-5");
        subscriber.onMessage("bank", "remote:faction:deposit:" + id + ":-3");
        assertEquals(10, manager.getFactionBalance("silver"), 0);
    }

    @Test
    public void simultaneousWithdrawalsCannotBothSpendTheSameBalance() throws Exception {
        FactionManager manager = new FactionManager(null, () -> true);
        UUID id = manager.createFaction(UUID.randomUUID(), "Silver").getId();
        assertTrue(manager.deposit(id, 10));
        CountDownLatch start = new CountDownLatch(1);
        Supplier<Boolean> withdraw = () -> {
            try {
                start.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            return manager.withdraw(id, 10);
        };
        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(withdraw);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(withdraw);
        start.countDown();
        assertTrue(first.get(5, TimeUnit.SECONDS) ^ second.get(5, TimeUnit.SECONDS));
        assertEquals(0, manager.getFactionBalance("silver"), 0);
    }

    @Test
    public void factionNameMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionManager manager = new FactionManager(executor, () -> true);

            assertNull(manager.getFaction("missing"));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionIdMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionManager manager = new FactionManager(executor, () -> true);

            assertNull(manager.getFaction(UUID.randomUUID()));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionPlayerMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true);

            assertNull(manager.getOrLoad(UUID.randomUUID()));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void factionPlayerNameMissOnTickThreadWarmsCacheWithoutLoading() {
        NoopDatabaseExecutor executor = new NoopDatabaseExecutor();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> true);

            assertNull(manager.getOrLoad("missing"));
            assertEquals(1, executor.tasks.get());
        } finally {
            executor.shutdown();
        }
    }

    private static final class NoopDatabaseExecutor extends DatabaseExecutor {
        private final AtomicInteger tasks = new AtomicInteger();

        @Override
        public CompletableFuture<Void> run(CheckedRunnable runnable) {
            tasks.incrementAndGet();
            return CompletableFuture.completedFuture(null);
        }
    }
}
