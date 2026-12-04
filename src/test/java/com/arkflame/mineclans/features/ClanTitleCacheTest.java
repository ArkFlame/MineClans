package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import org.junit.Test;

public class ClanTitleCacheTest {

    @Test
    public void unknownClanHasNoTitleAndOneLoadIsStartedWhileItRuns() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();

        assertNull(cache.get(clan));
        assertTrue(cache.beginLoad(clan));
        assertFalse("a second request while the first load runs must not start another", cache.beginLoad(clan));

        cache.finishLoad(clan, "Reaper");

        assertEquals("Reaper", cache.get(clan));
        assertFalse("a loaded clan is not reloaded by placeholder requests", cache.beginLoad(clan));
    }

    @Test
    public void clanWithoutAnyTitleIsStillLoadedOnlyOnce() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();

        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, null);

        assertNull(cache.get(clan));
        assertFalse(cache.beginLoad(clan));
    }

    @Test
    public void failedLoadCanBeRetried() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();

        assertTrue(cache.beginLoad(clan));
        cache.abortLoad(clan);

        assertTrue(cache.beginLoad(clan));
    }

    @Test
    public void forgetDropsTheTitleAndTheNextRequestReloads() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, "Slayer");

        cache.forget(clan);

        assertNull(cache.get(clan));
        assertTrue(cache.beginLoad(clan));
    }

    @Test
    public void putFromAGrantSetsTheTitleAndCountsAsLoaded() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();

        cache.put(clan, "Slayer");

        assertEquals("Slayer", cache.get(clan));
        assertFalse(cache.beginLoad(clan));
    }

    @Test
    public void aLoadInFlightWhenTheClanIsDisbandedCannotWriteBack() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        Deque<Runnable> databaseLane = new ArrayDeque<>();
        long token = cache.generation(clan);
        assertTrue(cache.beginLoad(clan));
        // The read is queued on the database lane and has not run yet.
        databaseLane.add(() -> cache.finishLoad(clan, token, "Reaper"));

        cache.forget(clan);
        databaseLane.poll().run();

        assertNull("a disbanded clan must not get its old title back", cache.get(clan));
        assertTrue("the next request starts a fresh load", cache.beginLoad(clan));
    }

    @Test
    public void aGrantInFlightWhenTheClanIsDisbandedCannotWriteBack() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        long token = cache.generation(clan);

        cache.forget(clan);

        assertFalse(cache.put(clan, token, "Slayer"));
        assertNull(cache.get(clan));
        assertTrue(cache.beginLoad(clan));
    }

    @Test
    public void aStaleAbortCannotCancelANewerLoad() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        long token = cache.generation(clan);
        assertTrue(cache.beginLoad(clan));

        cache.forget(clan);
        assertTrue(cache.beginLoad(clan));
        cache.abortLoad(clan, token);

        assertFalse("the newer load is still pending", cache.beginLoad(clan));
    }

    @Test
    public void clansAreTrackedIndependently() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        cache.put(first, "Slayer");

        assertNull(cache.get(second));
        assertTrue(cache.beginLoad(second));
    }

    @Test
    public void aForgottenClanWithNoOutstandingTokenLeavesNoGenerationEntry() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        assertTrue(cache.beginLoad(clan));
        cache.finishLoad(clan, "Reaper");

        cache.forget(clan);

        assertEquals("no token can be outstanding, so the generation must not be kept", 0, cache.trackedGenerations());
        assertTrue(cache.beginLoad(clan));
    }

    @Test
    public void theGenerationEntryIsKeptWhileAGrantTokenIsOutstandingAndDroppedAfterIt() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        long token = cache.generation(clan);

        cache.forget(clan);
        assertEquals(1, cache.trackedGenerations());

        assertFalse(cache.put(clan, token, "Slayer"));
        assertEquals("the stale grant released its token, so the entry is evicted", 0, cache.trackedGenerations());
        assertNull(cache.get(clan));
    }

    @Test
    public void aStaleTokenStaysRejectedWhileAnotherHolderStillHoldsAToken() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID clan = UUID.randomUUID();
        long stale = cache.generation(clan);
        cache.forget(clan);
        long fresh = cache.generation(clan);

        assertTrue(cache.put(clan, fresh, "Slayer"));
        assertEquals("the stale token is still outstanding, so the generation stays", 1, cache.trackedGenerations());

        assertFalse("an evicted-looking generation must not accept the stale token", cache.put(clan, stale, "Reaper"));
        assertEquals("Slayer", cache.get(clan));
    }
}
