package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Test;

/**
 * The denial-message cooldown. Entries must not outlive their reason: a quit drops one player, and a claim listener
 * that is unregistered (claims disabled mid-session) drops everyone.
 */
public class ProtectionMessageThrottleTest {

    private final AtomicLong now = new AtomicLong(1_000L);
    private final ProtectionMessageThrottle throttle = new ProtectionMessageThrottle(now::get);

    @Test
    public void secondMessageInsideTheWindowIsSuppressed() {
        UUID player = UUID.randomUUID();
        assertTrue(throttle.takeSlot(player));
        now.set(1_000L + ProtectionMessageThrottle.COOLDOWN_MS - 1);
        assertFalse(throttle.takeSlot(player));
    }

    @Test
    public void forgetReleasesOnlyThatPlayer() {
        UUID quitter = UUID.randomUUID();
        UUID stayer = UUID.randomUUID();
        assertTrue(throttle.takeSlot(quitter));
        assertTrue(throttle.takeSlot(stayer));

        throttle.forget(quitter);

        assertTrue("a quitting player gets a fresh slot on return", throttle.takeSlot(quitter));
        assertFalse("other players keep their cooldown", throttle.takeSlot(stayer));
    }

    @Test
    public void clearReleasesEveryPlayerWhenClaimsAreDisabled() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertTrue(throttle.takeSlot(first));
        assertTrue(throttle.takeSlot(second));

        throttle.clear();

        assertTrue("after the listener is unregistered no stale cooldown may survive", throttle.takeSlot(first));
        assertTrue(throttle.takeSlot(second));
    }
}
