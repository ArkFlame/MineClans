package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Slow-mode state on the chat path, without a server. The enabled switch is replaced so reserve() runs.
 */
public class SlowChatFeatureTest {

    private UUID clan;
    private UUID player;
    private BooleanSupplier originalCheck;

    @Before
    public void setUp() {
        originalCheck = SlowChatFeature.enabledCheck;
        SlowChatFeature.enabledCheck = () -> true;
        SlowChatFeature.clearSendsForTests();
        clan = UUID.randomUUID();
        player = UUID.randomUUID();
    }

    @After
    public void tearDown() {
        SlowChatFeature.enabledCheck = originalCheck;
        SlowChatFeature.forget(clan);
        SlowChatFeature.clearSendsForTests();
    }

    /** A message that never reaches the clan must not hold the player back for the next one. */
    @Test
    public void releasedSlotLetsThePlayerSpeakAgain() {
        SlowChatFeature.set(clan, 10);
        long sentAt = 1_000_000L;
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, sentAt));
        assertTrue(SlowChatFeature.reserve(clan, player, false, sentAt + 1000) > 0);

        SlowChatFeature.release(player, sentAt);

        assertEquals(0, SlowChatFeature.reserve(clan, player, false, sentAt + 1000));
    }

    /** A release for an older send must not undo a newer one. */
    @Test
    public void releaseIgnoresASendThatIsNotTheLatest() {
        SlowChatFeature.set(clan, 10);
        long first = 1_000_000L;
        long second = first + 10_000L;
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, first));
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, second));

        SlowChatFeature.release(player, first);

        assertTrue(SlowChatFeature.reserve(clan, player, false, second + 1000) > 0);
    }

    /** Disbanding a clan removes its slow-mode setting rather than leaving it behind. */
    @Test
    public void forgetRemovesTheClanSlowMode() {
        SlowChatFeature.set(clan, 30);
        assertEquals(30, SlowChatFeature.seconds(clan));

        SlowChatFeature.forget(clan);

        assertEquals(0, SlowChatFeature.seconds(clan));
    }

    /** A send older than the longest slow-mode window can never hold anyone back, so it is dropped on the next send. */
    @Test
    public void sendsOlderThanTheLongestWindowArePrunedOnTheNextSend() {
        long start = 1_000_000L;
        SlowChatFeature.set(clan, 10);
        for (int i = 0; i < 50; i++) {
            assertEquals(0, SlowChatFeature.reserve(clan, UUID.randomUUID(), false, start));
        }
        assertEquals(50, SlowChatFeature.trackedSenders());

        long later = start + SlowChatRules.MAX_SECONDS * 1000L;
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, later));

        assertEquals("only the fresh send is still tracked", 1, SlowChatFeature.trackedSenders());
    }

    /** A recent send is kept, so a player cannot skip the wait by quitting and rejoining. */
    @Test
    public void recentSendsSurviveThePruneSoRelogDoesNotSkipTheWait() {
        long start = 1_000_000L;
        SlowChatFeature.set(clan, 30);
        assertEquals(0, SlowChatFeature.reserve(clan, player, false, start));
        assertEquals(0, SlowChatFeature.reserve(clan, UUID.randomUUID(), false, start + 1000));

        assertTrue(SlowChatFeature.reserve(clan, player, false, start + 2000) > 0);
        assertEquals(2, SlowChatFeature.trackedSenders());
    }
}
