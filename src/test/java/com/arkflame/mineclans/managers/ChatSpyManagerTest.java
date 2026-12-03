package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class ChatSpyManagerTest {

    private final UUID factionA = UUID.randomUUID();
    private final UUID factionB = UUID.randomUUID();

    @Test
    public void spyReceivesOtherFactionsChat() {
        assertTrue(ChatSpyManager.shouldReceive(true, factionA, factionB));
        assertTrue(ChatSpyManager.shouldReceive(true, null, factionB));
    }

    @Test
    public void spyDoesNotReceiveOwnFactionChatTwice() {
        assertFalse(ChatSpyManager.shouldReceive(true, factionA, factionA));
    }

    @Test
    public void nonSpyNeverReceives() {
        assertFalse(ChatSpyManager.shouldReceive(false, factionA, factionB));
    }

    @Test
    public void messagesWithoutSenderFactionAreIgnored() {
        assertFalse(ChatSpyManager.shouldReceive(true, factionA, null));
    }

    @Test
    public void toggleFlipsStateAndReportsNewValue() {
        ChatSpyManager manager = ChatSpyManager.getInstance();
        UUID player = UUID.randomUUID();

        assertFalse(manager.isSpying(player));
        assertTrue(manager.toggle(player));
        assertTrue(manager.isSpying(player));
        assertFalse(manager.toggle(player));
        assertFalse(manager.isSpying(player));
    }
}
