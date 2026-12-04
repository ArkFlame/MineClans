package com.arkflame.mineclans.providers.redis;

import java.util.logging.Logger;

import org.junit.Test;

/**
 * Jedis drops the whole subscription when onMessage throws. One malformed packet from any server must therefore be
 * dropped on its own, not end the subscription until the reconnect.
 */
public class FactionMessageSubMalformedTest {

    private static final String CHANNEL = "mineclans";
    private static final String OWN = "local";

    private final FactionMessageSub sub = new FactionMessageSub(null, null, CHANNEL, OWN,
            Logger.getLogger("FactionMessageSubMalformedTest"));

    @Test
    public void messageWithoutSenderSeparatorIsIgnored() {
        sub.onMessage(CHANNEL, "garbage-without-separator");
    }

    @Test
    public void truncatedFactionPacketIsContained() {
        sub.onMessage(CHANNEL, "remote:faction:deposit");
    }

    @Test
    public void truncatedPlayerPacketIsContained() {
        sub.onMessage(CHANNEL, "remote:player:power");
    }

    @Test
    public void emptyBodyIsContained() {
        sub.onMessage(CHANNEL, "remote:");
        sub.onMessage(CHANNEL, ":");
    }

    @Test
    public void ownMessagesAreStillSkippedBeforeParsing() {
        sub.onMessage(CHANNEL, OWN + ":faction");
    }
}
