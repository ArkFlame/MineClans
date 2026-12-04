package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BankPromptStateTest {
    private static final long T0 = 1_000_000L;

    @Test
    public void consumeReturnsTheArmedTypeOnlyOnce() {
        BankPromptState state = new BankPromptState();
        state.arm("DEPOSIT", T0);
        assertEquals("DEPOSIT", state.consume(T0 + 1));
        // Regression: a finished prompt used to stay armed, so the next chat lines were eaten for 30 s.
        assertNull(state.consume(T0 + 2));
        assertFalse(state.isPending(T0 + 2));
    }

    @Test
    public void peekDoesNotConsume() {
        BankPromptState state = new BankPromptState();
        state.arm("WITHDRAWAL", T0);
        assertEquals("WITHDRAWAL", state.peek(T0 + 5));
        assertTrue(state.isPending(T0 + 5));
    }

    @Test
    public void expiresAfterThirtySecondsInclusiveOfTheBoundary() {
        BankPromptState state = new BankPromptState();
        state.arm("DEPOSIT", T0);
        assertTrue(state.isPending(T0 + 30_000));
        assertFalse(state.isPending(T0 + 30_001));
        assertNull(state.consume(T0 + 30_001));
    }

    @Test
    public void onlyOnePendingPromptSecondArmReplacesFirst() {
        BankPromptState state = new BankPromptState();
        long first = state.arm("DEPOSIT", T0);
        long second = state.arm("WITHDRAWAL", T0 + 10);
        assertTrue(second != first);
        assertEquals("WITHDRAWAL", state.consume(T0 + 11));
        assertNull(state.consume(T0 + 12));
    }

    @Test
    public void expiryMessageOnlyFiresForTheSamePrompt() {
        BankPromptState state = new BankPromptState();
        long first = state.arm("DEPOSIT", T0);
        // The first prompt was consumed, then the player opened a new one.
        state.consume(T0 + 1);
        long second = state.arm("WITHDRAWAL", T0 + 2);
        assertFalse(state.expireIfCurrent(first));
        assertTrue(state.isPending(T0 + 3));
        assertTrue(state.expireIfCurrent(second));
        assertNull(state.consume(T0 + 4));
    }

    @Test
    public void cancelClearsThePrompt() {
        BankPromptState state = new BankPromptState();
        state.arm("DEPOSIT", T0);
        state.cancel();
        assertNull(state.consume(T0 + 1));
        assertFalse(state.isPending(T0 + 1));
    }

    @Test
    public void emptyStateIsNotPending() {
        BankPromptState state = new BankPromptState();
        assertFalse(state.isPending(T0));
        assertNull(state.peek(T0));
        assertFalse(state.expireIfCurrent(0L));
    }
}
