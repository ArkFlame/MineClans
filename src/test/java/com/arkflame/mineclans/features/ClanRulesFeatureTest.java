package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class ClanRulesFeatureTest {
    @Test
    public void auditKeysSortChronologicallyAndStayUniqueWithinOneMillisecond() {
        String older = AuditLogFeature.key(1_000L, 1);
        String newer = AuditLogFeature.key(2_000L, 1);
        String sameMillis = AuditLogFeature.key(2_000L, 2);
        assertTrue(older.compareTo(newer) < 0);
        assertTrue(newer.compareTo(sameMillis) < 0);
        assertEquals(2_000L, AuditLogFeature.millisOf(newer));
        assertEquals(0L, AuditLogFeature.millisOf("garbage-key"));
    }

    @Test
    public void auditListsNewestFirstAndPagesWithoutOverlap() {
        List<String> keys = Arrays.asList(
                AuditLogFeature.key(1_000L, 1), AuditLogFeature.key(3_000L, 1), AuditLogFeature.key(2_000L, 1));
        List<String> newestFirst = AuditLogFeature.sortedNewestFirst(keys);
        assertEquals(AuditLogFeature.key(3_000L, 1), newestFirst.get(0));
        assertEquals(AuditLogFeature.key(1_000L, 1), newestFirst.get(2));

        assertEquals(2, AuditLogFeature.pageCount(9, 5));
        assertEquals(1, AuditLogFeature.pageCount(0, 8));
        assertEquals(2, AuditLogFeature.pageKeys(newestFirst, 1, 2).size());
        assertEquals(newestFirst.get(2), AuditLogFeature.pageKeys(newestFirst, 2, 2).get(0));
        assertTrue(AuditLogFeature.pageKeys(newestFirst, 9, 2).isEmpty());
        // Pages below 1 have always shown the first page.
        assertEquals(newestFirst.subList(0, 2), AuditLogFeature.pageKeys(newestFirst, 0, 2));
    }

    @Test
    public void auditPrunesOnlyTheOldestEntriesBeyondTheLimit() {
        List<String> keys = Arrays.asList(
                AuditLogFeature.key(4_000L, 1), AuditLogFeature.key(1_000L, 1),
                AuditLogFeature.key(3_000L, 1), AuditLogFeature.key(2_000L, 1));
        assertEquals(Collections.singletonList(AuditLogFeature.key(1_000L, 1)),
                AuditLogFeature.keysToPrune(keys, 3));
        assertTrue(AuditLogFeature.keysToPrune(keys, 4).isEmpty());
        assertEquals(3, AuditLogFeature.keysToPrune(keys, 1).size());
    }

    @Test
    public void auditValuesKeepTheirFieldsAndDropSeparators() {
        String stored = AuditLogFeature.value("kick", "Ann|Bob", "Carl");
        String[] parts = AuditLogFeature.parse(stored);
        assertEquals("kick", parts[0]);
        assertEquals("Ann/Bob", parts[1]);
        assertEquals("Carl", parts[2]);
        assertEquals("?", AuditLogFeature.parse(null)[0]);
    }

    @Test
    public void rejoinCooldownBlocksUntilTheExpiryInstant() {
        long now = 10_000_000L;
        long expiry = RejoinCooldownFeature.expiresAt(now, 60);
        assertEquals(now + 3_600_000L, expiry);
        assertTrue(RejoinCooldownFeature.isBlocked(expiry, now));
        assertTrue(RejoinCooldownFeature.isBlocked(expiry, expiry - 1));
        assertFalse(RejoinCooldownFeature.isBlocked(expiry, expiry));
        assertEquals(expiry, RejoinCooldownFeature.parseExpiry(" " + expiry + " "));
        assertEquals(0L, RejoinCooldownFeature.parseExpiry("soon"));
    }

    @Test
    public void muteMinutesAreBoundedAndRejectGarbage() {
        assertEquals(1, MuteFeature.parseMinutes("1", 1440));
        assertEquals(1440, MuteFeature.parseMinutes("1440", 1440));
        assertEquals(-1, MuteFeature.parseMinutes("1441", 1440));
        assertEquals(-1, MuteFeature.parseMinutes("0", 1440));
        assertEquals(-1, MuteFeature.parseMinutes("-5", 1440));
        assertEquals(-1, MuteFeature.parseMinutes("ten", 1440));
    }

    @Test
    public void muteEndsAtItsExpiryInstant() {
        long now = 5_000L;
        long expiry = MuteFeature.expiresAt(now, 2);
        assertEquals(now + 120_000L, expiry);
        assertTrue(MuteFeature.isActive(expiry, expiry - 1));
        assertFalse(MuteFeature.isActive(expiry, expiry));
        assertEquals(0L, MuteFeature.parseExpiry("never"));
    }

    @Test
    public void newFeatureMessagesExistInEveryCatalog() throws Exception {
        YamlConfiguration messages = load("messages.yml");
        YamlConfiguration english = load("lang/en.yml");
        YamlConfiguration spanish = load("lang/es.yml");
        String[] keys = {"audit.usage", "audit.no-permission", "audit.empty", "audit.header", "audit.line",
                "mute.usage", "mute.unmute-usage", "mute.no-permission", "mute.invalid-duration",
                "mute.player-missing", "mute.not-member", "mute.self", "mute.superior", "mute.done",
                "mute.undone", "mute.muted", "rejoin.cooldown"};
        for (String key : keys) {
            assertTrue(key, messages.contains("features." + key));
            assertTrue(key, english.contains("features." + key));
            assertTrue(key, spanish.contains("features." + key));
        }
    }

    @Test
    public void unmuteOnlyLiftsTheMuteOfTheClanItIsFor() {
        java.util.UUID player = java.util.UUID.randomUUID();
        java.util.UUID clanA = java.util.UUID.randomUUID();
        java.util.UUID clanB = java.util.UUID.randomUUID();
        long now = System.currentTimeMillis();
        MuteFeature.ACTIVE.put(player, new MuteFeature.Mute(clanB, now + 60_000L));
        try {
            MuteFeature.forgetCached(player, clanA);
            assertTrue(MuteFeature.isMuted(player, clanB, now));

            MuteFeature.forgetCached(player, clanB);
            assertFalse(MuteFeature.isMuted(player, clanB, now));
        } finally {
            // MuteFeature.ACTIVE is a static cache shared by every test in the JVM.
            MuteFeature.ACTIVE.remove(player);
        }
    }

    private YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/" + path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
