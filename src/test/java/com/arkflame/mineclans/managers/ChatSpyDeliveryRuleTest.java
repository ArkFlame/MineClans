package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

/** The gate notifySpies applies to each online player: spying, the staff permission and the faction check. */
public class ChatSpyDeliveryRuleTest {

    @Test
    public void spyWithPermissionFromAnotherFactionReceivesTheCopy() {
        assertTrue(ChatSpyManager.shouldNotify(true, true, UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    public void spyWhoLostThePermissionReceivesNothing() {
        assertFalse(ChatSpyManager.shouldNotify(true, false, UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    public void spyFromTheSenderFactionDoesNotReceiveTheCopy() {
        UUID clan = UUID.randomUUID();
        assertFalse(ChatSpyManager.shouldNotify(true, true, clan, clan));
    }

    @Test
    public void spyWithoutAClanStillReceivesOtherClansChat() {
        assertTrue(ChatSpyManager.shouldNotify(true, true, null, UUID.randomUUID()));
    }

    @Test
    public void playerWhoIsNotSpyingOrASenderWithoutAClanReceivesNothing() {
        assertFalse(ChatSpyManager.shouldNotify(false, true, null, UUID.randomUUID()));
        assertFalse(ChatSpyManager.shouldNotify(true, true, null, null));
    }
}
