package com.arkflame.mineclans.services;

import static org.junit.Assert.*;

import org.junit.Test;

public class InviteExpiryTest {
    @Test
    public void invitationsExpireAtTheDeadlineAndLegacyInvitesRemainValid() {
        long deadline = InviteExpiry.deadline(1000, 2);
        assertEquals(121000L, deadline);
        assertTrue(InviteExpiry.active(deadline, deadline - 1));
        assertFalse(InviteExpiry.active(deadline, deadline));
        assertTrue(InviteExpiry.active(0, deadline));
    }

    @Test
    public void invalidDurationUsesDefault() {
        assertEquals(90, InviteExpiry.minutes(90));
        assertEquals(1440, InviteExpiry.minutes(-1));
        assertEquals(1440, InviteExpiry.minutes("invalid"));
    }
}
