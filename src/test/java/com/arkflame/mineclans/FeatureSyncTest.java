package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.FeatureSync.Action;

/** Characterizes the toggle diff that syncFeatureRuntime applies on enable and reload. */
public class FeatureSyncTest {

    @Test
    public void plainListenersRegisterOnlyWhenWantedAndMissing() {
        assertEquals(Action.REGISTER, FeatureSync.decide(true, false));
        assertEquals(Action.NONE, FeatureSync.decide(true, true));
        assertEquals(Action.NONE, FeatureSync.decide(false, false));
        assertEquals(Action.UNREGISTER, FeatureSync.decide(false, true));
    }

    @Test
    public void chatListenerIsBuiltOnlyWhenChatOrBankIsOn() {
        assertEquals(Action.NONE, FeatureSync.chat(false, false, false, false, false));
        assertEquals(Action.REGISTER, FeatureSync.chat(false, false, false, true, false));
        assertEquals(Action.REGISTER, FeatureSync.chat(false, false, false, false, true));
    }

    @Test
    public void chatListenerRebuildsWhenItsFlagsChange() {
        assertEquals(Action.NONE, FeatureSync.chat(true, true, false, true, false));
        assertEquals(Action.REBUILD, FeatureSync.chat(true, true, false, true, true));
        assertEquals(Action.REBUILD, FeatureSync.chat(true, true, true, false, true));
        assertEquals(Action.UNREGISTER, FeatureSync.chat(true, true, false, false, false));
    }
}
