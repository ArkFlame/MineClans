package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.services.DisbandConfirmation.Step;

public class DisbandConfirmationTest {

    private static final long WINDOW = 30_000L;

    @Test
    public void firstRunAsksForConfirmationAndNeverDisbandsStraightAway() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();

        assertEquals(Step.PROMPT, confirmations.step(leader, false, WINDOW, 1_000L));
    }

    @Test
    public void confirmInsideTheWindowProceedsAndUsesTheConfirmationOnce() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();
        confirmations.step(leader, false, WINDOW, 1_000L);

        assertEquals(Step.PROCEED, confirmations.step(leader, true, WINDOW, 20_000L));
        // The confirmation was spent, so a second confirm starts a new prompt
        assertEquals(Step.PROMPT, confirmations.step(leader, true, WINDOW, 21_000L));
    }

    @Test
    public void confirmAfterTheWindowPromptsAgain() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();
        confirmations.step(leader, false, WINDOW, 1_000L);

        assertEquals(Step.PROMPT, confirmations.step(leader, true, WINDOW, 1_000L + WINDOW + 1));
    }

    @Test
    public void confirmWithoutAPriorPromptPrompts() {
        DisbandConfirmation confirmations = new DisbandConfirmation();

        assertEquals(Step.PROMPT, confirmations.step(UUID.randomUUID(), true, WINDOW, 5_000L));
    }

    @Test
    public void confirmationOnTheDeadlineStillCounts() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();
        confirmations.step(leader, false, WINDOW, 0L);

        assertEquals(Step.PROCEED, confirmations.step(leader, true, WINDOW, WINDOW));
    }

    @Test
    public void rePromptingRestartsTheWindow() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();
        confirmations.step(leader, false, WINDOW, 0L);
        confirmations.step(leader, false, WINDOW, 25_000L);

        // The window now runs from the second prompt, so a confirm at 40 seconds still counts
        assertEquals(Step.PROCEED, confirmations.step(leader, true, WINDOW, 40_000L));
    }

    @Test
    public void promptsAreTrackedPerPlayer() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        confirmations.step(one, false, WINDOW, 0L);

        assertEquals(Step.PROMPT, confirmations.step(two, true, WINDOW, 1_000L));
        assertEquals(Step.PROCEED, confirmations.step(one, true, WINDOW, 1_000L));
    }

    @Test
    public void clearDropsAPendingPrompt() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        UUID leader = UUID.randomUUID();
        confirmations.step(leader, false, WINDOW, 0L);

        confirmations.clear(leader);

        assertEquals(Step.PROMPT, confirmations.step(leader, true, WINDOW, 1_000L));
    }

    @Test
    public void expiredPromptsAreDroppedOnceTheMapGrows() {
        DisbandConfirmation confirmations = new DisbandConfirmation();
        for (int i = 0; i < 100; i++) {
            confirmations.step(UUID.randomUUID(), false, WINDOW, 0L);
        }
        assertEquals(100, confirmations.pending());

        // A later run, after every earlier window has expired, prunes them and stores only itself
        confirmations.step(UUID.randomUUID(), false, WINDOW, 10 * WINDOW);

        assertEquals(1, confirmations.pending());
    }
}
