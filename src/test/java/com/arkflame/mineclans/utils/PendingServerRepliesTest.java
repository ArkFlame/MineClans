package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.Test;

public class PendingServerRepliesTest {

    private static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Consumer<String> callback() {
        return name -> { };
    }

    @Test
    public void replyCompletesOnlyTheAskingPlayer() {
        PendingServerReplies replies = new PendingServerReplies(20_000);
        Consumer<String> alice = callback();
        replies.ask(ALICE, alice, 1_000);
        assertNull("bob never asked, so a reply for him finds nothing", replies.answer(BOB));
        assertSame(alice, replies.answer(ALICE));
        assertEquals(0, replies.size());
    }

    @Test
    public void repliesFollowTheOrderOfOnePlayersRequests() {
        PendingServerReplies replies = new PendingServerReplies(20_000);
        Consumer<String> first = callback();
        Consumer<String> second = callback();
        replies.ask(ALICE, first, 1_000);
        replies.ask(ALICE, second, 1_500);
        assertSame(first, replies.answer(ALICE));
        assertSame(second, replies.answer(ALICE));
        assertNull(replies.answer(ALICE));
    }

    @Test
    public void expiryHandsBackOnlyTheRequestsPastTheTimeout() {
        PendingServerReplies replies = new PendingServerReplies(20_000);
        Consumer<String> old = callback();
        Consumer<String> fresh = callback();
        Consumer<String> bobOld = callback();
        replies.ask(ALICE, old, 1_000);
        replies.ask(ALICE, fresh, 19_000);
        replies.ask(BOB, bobOld, 2_000);

        // At 22.5 s the cutoff is 2.5 s: the requests asked at 1 s and 2 s are past it, the one asked at 19 s is not.
        List<Consumer<String>> expired = replies.expire(22_500);
        assertEquals(2, expired.size());
        assertTrue(expired.contains(old));
        assertTrue(expired.contains(bobOld));
        assertSame("a request inside the timeout keeps waiting", fresh, replies.answer(ALICE));
        assertNull(replies.answer(BOB));
    }

    @Test
    public void answeredRequestIsNotExpiredLater() {
        PendingServerReplies replies = new PendingServerReplies(20_000);
        replies.ask(ALICE, callback(), 1_000);
        assertTrue(replies.answer(ALICE) != null);
        assertTrue("a reply that arrived in time is not handed back again", replies.expire(60_000).isEmpty());
    }

    @Test
    public void noReplyForAnyPlayerLeavesNothingBehind() {
        PendingServerReplies replies = new PendingServerReplies(20_000);
        replies.ask(ALICE, callback(), 0);
        replies.expire(100_000);
        assertEquals(0, replies.size());
        assertNull(replies.answer(ALICE));
    }
}
