package com.arkflame.mineclans.features;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.After;
import org.junit.Test;

import com.arkflame.mineclans.features.MuteFeature.Mute;

/** A mute load that finishes after the player quit must not put the mute back in the chat cache. */
public class MuteJoinRaceTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000042");
    private static final UUID CLAN = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    /** MuteFeature keeps its session and cache in statics; a failed test must not leak them into the next one. */
    @After
    public void resetSharedMuteState() {
        MuteFeature.endSession(PLAYER);
        MuteFeature.ACTIVE.remove(PLAYER);
    }

    @Test
    public void loadThatFinishesWhileOnlineIsCached() {
        Object session = MuteFeature.beginSession(PLAYER);
        assertTrue(MuteFeature.cacheIfCurrent(PLAYER, session, new Mute(CLAN, Long.MAX_VALUE)));
        assertTrue(MuteFeature.isMuted(PLAYER, CLAN, 0L));
        MuteFeature.endSession(PLAYER);
    }

    @Test
    public void loadThatFinishesAfterQuitIsDropped() {
        Object session = MuteFeature.beginSession(PLAYER);
        MuteFeature.endSession(PLAYER); // the player quit while the load was in flight
        assertFalse(MuteFeature.cacheIfCurrent(PLAYER, session, new Mute(CLAN, Long.MAX_VALUE)));
        assertFalse(MuteFeature.isMuted(PLAYER, CLAN, 0L));
        assertNull(MuteFeature.ACTIVE.get(PLAYER));
    }

    @Test
    public void rejoinMakesTheOldLoadStale() {
        Object first = MuteFeature.beginSession(PLAYER);
        MuteFeature.endSession(PLAYER);
        Object second = MuteFeature.beginSession(PLAYER); // quit then join again before the old load ends
        assertFalse(MuteFeature.cacheIfCurrent(PLAYER, first, new Mute(CLAN, Long.MAX_VALUE)));
        assertTrue(MuteFeature.cacheIfCurrent(PLAYER, second, new Mute(CLAN, Long.MAX_VALUE)));
        MuteFeature.endSession(PLAYER);
    }

    @Test
    public void nullSessionNeverCaches() {
        assertFalse(MuteFeature.cacheIfCurrent(PLAYER, null, new Mute(CLAN, Long.MAX_VALUE)));
    }
}
