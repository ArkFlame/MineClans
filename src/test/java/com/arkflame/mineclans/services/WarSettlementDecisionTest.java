package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import java.util.concurrent.CompletableFuture;

import org.junit.Test;

import com.arkflame.mineclans.services.WarService.Announcement;

/**
 * A war result is announced only when its payout and history writes were admitted and completed. The decision is
 * driven here with fake write results instead of a database.
 */
public class WarSettlementDecisionTest {

    @Test
    public void admittedAndCompletedWritesAnnounce() {
        assertEquals(Announcement.ANNOUNCE, WarService.decideAnnouncement(true, null));
    }

    @Test
    public void writeSkippedBecauseAClanIsDisbandingIsNotAnnounced() {
        assertEquals(Announcement.SKIP_NOT_ADMITTED, WarService.decideAnnouncement(false, null));
    }

    @Test
    public void writeThatDidNotCompleteIsNotAnnounced() {
        assertEquals(Announcement.SKIP_NOT_ADMITTED, WarService.decideAnnouncement(null, null));
    }

    @Test
    public void failedWriteIsNotAnnouncedEvenWhenAdmitted() {
        assertEquals(Announcement.SKIP_FAILED,
                WarService.decideAnnouncement(true, new IllegalStateException("payout failed")));
    }

    @Test
    public void fakeFailedFutureIsNotAnnounced() throws Exception {
        CompletableFuture<Boolean> write = new CompletableFuture<>();
        write.completeExceptionally(new IllegalStateException("history insert failed"));

        Boolean admitted = null;
        Throwable error = null;
        try {
            admitted = write.get();
        } catch (java.util.concurrent.ExecutionException failed) {
            error = failed.getCause();
        }

        assertEquals(Announcement.SKIP_FAILED, WarService.decideAnnouncement(admitted, error));
    }

    @Test
    public void fakeCompletedFutureAnnouncesOnlyWhenAdmitted() throws Exception {
        assertEquals(Announcement.ANNOUNCE,
                WarService.decideAnnouncement(CompletableFuture.completedFuture(true).get(), null));
        assertEquals(Announcement.SKIP_NOT_ADMITTED,
                WarService.decideAnnouncement(CompletableFuture.completedFuture(false).get(), null));
    }
}
