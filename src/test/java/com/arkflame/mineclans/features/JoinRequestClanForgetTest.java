package com.arkflame.mineclans.features;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.UUID;

import org.junit.Test;

/** A disbanded clan's pending-request name cache and alert cooldown must not outlive the clan. */
public class JoinRequestClanForgetTest {

    @Test
    public void disbandDropsThePendingNameCacheOfTheClan() {
        UUID clan = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        JoinRequestFeature.rememberNames(clan, Collections.singletonMap("key", "Alpha"));
        JoinRequestFeature.rememberNames(other, Collections.singletonMap("key", "Beta"));
        assertTrue(JoinRequestFeature.holdsClan(clan));

        JoinRequestFeature.forgetClan(clan);

        assertFalse("the disbanded clan's request names are gone", JoinRequestFeature.holdsClan(clan));
        assertTrue("other clans keep their cache", JoinRequestFeature.holdsClan(other));
    }

    @Test
    public void forgetClanAcceptsNull() {
        JoinRequestFeature.forgetClan(null);
    }
}
