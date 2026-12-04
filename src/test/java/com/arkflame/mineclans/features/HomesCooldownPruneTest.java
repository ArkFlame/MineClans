package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

/** The home teleport cooldown map drops expired entries on quit and on read, and keeps live ones. */
public class HomesCooldownPruneTest {

    @Test
    public void liveCooldownSurvivesQuitSoRelogCannotSkipIt() {
        UUID player = UUID.randomUUID();
        HomesFeature.startCooldown(player, 10, 1_000L);
        HomesFeature.forgetExpiredCooldown(player, 5_000L);
        assertEquals(6_000L, HomesFeature.cooldownRemainingMillis(player, 5_000L));
    }

    @Test
    public void expiredCooldownIsForgottenOnQuit() {
        UUID player = UUID.randomUUID();
        HomesFeature.startCooldown(player, 10, 1_000L);
        int before = HomesFeature.cooldownEntries();
        HomesFeature.forgetExpiredCooldown(player, 11_000L);
        assertEquals(before - 1, HomesFeature.cooldownEntries());
        assertEquals(0L, HomesFeature.cooldownRemainingMillis(player, 11_000L));
    }

    @Test
    public void readAfterExpiryRemovesTheEntry() {
        UUID player = UUID.randomUUID();
        HomesFeature.startCooldown(player, 1, 2_000L);
        int before = HomesFeature.cooldownEntries();
        assertEquals(0L, HomesFeature.cooldownRemainingMillis(player, 9_000L));
        assertEquals(before - 1, HomesFeature.cooldownEntries());
    }

    @Test
    public void quitOfUnknownPlayerIsANoOp() {
        int before = HomesFeature.cooldownEntries();
        HomesFeature.forgetExpiredCooldown(UUID.randomUUID(), 1_000L);
        assertEquals(before, HomesFeature.cooldownEntries());
    }
}
