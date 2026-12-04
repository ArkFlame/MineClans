package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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
    public void clansAreTrackedIndependently() {
        ClanTitleCache cache = new ClanTitleCache();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        cache.put(first, "Slayer");

        assertNull(cache.get(second));
        assertTrue(cache.beginLoad(second));
    }
}
