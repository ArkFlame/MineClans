package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

/** The MOTD join throttle across quit and rejoin, driven by a fake clock. */
public class MotdJoinThrottleTest {

    private static final long WINDOW = 300_000L;

    /** A clock the test moves by hand. */
    private static final class FakeClock implements MotdJoinThrottle.Clock {
        long now = 1_000_000L;

        @Override
        public long nowMillis() {
            return now;
        }
    }

    @Test
    public void firstJoinShowsAndQuickRejoinIsThrottled() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        UUID player = UUID.randomUUID();

        assertTrue(throttle.tryShow(player, WINDOW));
        throttle.onQuit(player, WINDOW);
        clock.now += 60_000L;
        assertFalse("a quick rejoin inside the window does not repeat the MOTD", throttle.tryShow(player, WINDOW));
    }

    @Test
    public void rejoinAfterWindowShowsAgain() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        UUID player = UUID.randomUUID();

        assertTrue(throttle.tryShow(player, WINDOW));
        throttle.onQuit(player, WINDOW);
        clock.now += WINDOW;
        assertTrue(throttle.tryShow(player, WINDOW));
    }

    @Test
    public void quitAfterWindowDropsTheRecord() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        UUID player = UUID.randomUUID();

        throttle.tryShow(player, WINDOW);
        assertEquals(1, throttle.size());
        clock.now += WINDOW + 1L;
        throttle.onQuit(player, WINDOW);
        assertEquals("a record whose window has passed is pruned on quit", 0, throttle.size());
    }

    @Test
    public void quitInsideWindowKeepsTheRecordUntilItExpires() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        UUID player = UUID.randomUUID();

        throttle.tryShow(player, WINDOW);
        clock.now += 1_000L;
        throttle.onQuit(player, WINDOW);
        assertEquals(1, throttle.size());
    }

    @Test
    public void expiredRecordsOfOtherPlayersAreSweptOnNextJoin() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        for (int i = 0; i < 50; i++) {
            throttle.tryShow(UUID.randomUUID(), WINDOW);
        }
        assertEquals(50, throttle.size());
        clock.now += WINDOW;
        throttle.tryShow(UUID.randomUUID(), WINDOW);
        assertEquals("only the fresh record survives the sweep", 1, throttle.size());
    }

    @Test
    public void sizeStaysBoundedWhenEveryRecordIsStillInsideTheWindow() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        for (int i = 0; i < MotdJoinThrottle.MAX_TRACKED * 2; i++) {
            throttle.tryShow(UUID.randomUUID(), WINDOW);
            clock.now += 1L;
        }
        assertTrue("the map never grows past its cap", throttle.size() <= MotdJoinThrottle.MAX_TRACKED);
    }

    @Test
    public void disabledWindowNeverThrottlesAndStoresNothing() {
        FakeClock clock = new FakeClock();
        MotdJoinThrottle throttle = new MotdJoinThrottle(clock);
        UUID player = UUID.randomUUID();

        assertTrue(throttle.tryShow(player, 0L));
        assertTrue(throttle.tryShow(player, 0L));
        assertEquals(0, throttle.size());
    }
}
