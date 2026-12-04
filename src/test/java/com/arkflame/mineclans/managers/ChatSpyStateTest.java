package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

public class ChatSpyStateTest {

    private static final UUID STAFF = UUID.fromString("00000000-0000-0000-0000-00000000a001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000a002");

    @Test
    public void toggleFlipsSpyingOnAndOff() {
        ChatSpyState state = new ChatSpyState();
        assertTrue(state.toggle(STAFF));
        assertTrue(state.isSpying(STAFF));
        assertFalse(state.toggle(STAFF));
        assertFalse(state.isSpying(STAFF));
    }

    /** A staff member who quits while spying must not stay in the set: a rejoin starts with spying off. */
    @Test
    public void forgetEndsSpyingOnlyForThatPlayer() {
        ChatSpyState state = new ChatSpyState();
        state.toggle(STAFF);
        state.toggle(OTHER);
        state.forget(STAFF);
        assertFalse(state.isSpying(STAFF));
        assertTrue("other spies are untouched", state.isSpying(OTHER));
        assertFalse(state.isEmpty());
        state.forget(OTHER);
        assertTrue(state.isEmpty());
    }

    @Test
    public void forgettingAPlayerWhoWasNotSpyingIsHarmless() {
        ChatSpyState state = new ChatSpyState();
        state.forget(STAFF);
        assertTrue(state.isEmpty());
        assertTrue(state.toggle(STAFF));
    }
}
