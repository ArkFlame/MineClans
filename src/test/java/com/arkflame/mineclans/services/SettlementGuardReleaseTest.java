package com.arkflame.mineclans.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * Guards taken before a hand-off to the server thread or the database pool must be released when the hand-off is
 * refused, otherwise the war pair or the buffered quest progress stays stuck until restart.
 */
public class SettlementGuardReleaseTest {

    @Test
    public void warHandOffRefusedSynchronouslyReleasesTheSettlingKey() {
        Set<String> settling = ConcurrentHashMap.newKeySet();
        settling.add("a|b");

        try {
            WarService.handOffReleasingOnRefusal(settling, "a|b", () -> {
                throw new RejectedExecutionException("server is disabling");
            });
            fail("the refusal must propagate so the caller logs it");
        } catch (RejectedExecutionException expected) {
            // expected
        }

        assertFalse("a refused war hand-off must not leave the pair settling forever", settling.contains("a|b"));
    }

    @Test
    public void warHandOffThatIsScheduledKeepsTheSettlingKeyUntilTheWorkFinishes() {
        Set<String> settling = ConcurrentHashMap.newKeySet();
        settling.add("a|b");
        AtomicInteger scheduled = new AtomicInteger();

        WarService.handOffReleasingOnRefusal(settling, "a|b", scheduled::incrementAndGet);

        assertTrue("an accepted hand-off belongs to the later stage, which releases the key", settling.contains("a|b"));
        assertTrue(scheduled.get() == 1);
    }

    @Test
    public void bufferedQuestWriteRefusedSynchronouslyFailsItsFutureInsteadOfThrowing() {
        AtomicInteger ran = new AtomicInteger();

        CompletableFuture<Void> outcome = QuestService.submitBuffered(task -> {
            throw new RejectedExecutionException("database executor shutting down");
        }, () -> ran.incrementAndGet());

        assertTrue("the caller's exceptionally handler must restore the buffered progress", outcome.isCompletedExceptionally());
        assertTrue(ran.get() == 0);
    }
}
