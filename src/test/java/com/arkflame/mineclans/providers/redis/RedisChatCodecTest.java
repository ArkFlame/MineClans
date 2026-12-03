package com.arkflame.mineclans.providers.redis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RedisChatCodecTest {

    @Test
    public void bodyWithColonsAndColorsRoundTrips() {
        String line = "&6[Truce] [Clan] Bob&7: &fhello: world";
        String encoded = RedisChatCodec.encodeBody(line);
        assertEquals(line, RedisChatCodec.decodeBody(encoded));
    }

    @Test
    public void encodedBodyNeverContainsTheFieldSeparator() {
        String encoded = RedisChatCodec.encodeBody("a:b:c:d");
        assertFalse(encoded.contains(":"));
    }

    @Test
    public void unicodeSurvivesTheRoundTrip() {
        String line = "Hola ñandú ☃ é";
        assertEquals(line, RedisChatCodec.decodeBody(RedisChatCodec.encodeBody(line)));
    }

    @Test
    public void emptyAndNullBodiesDecodeToEmptyText() {
        assertEquals("", RedisChatCodec.decodeBody(""));
        assertEquals("", RedisChatCodec.decodeBody(null));
        assertEquals("", RedisChatCodec.decodeBody(RedisChatCodec.encodeBody(null)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void malformedBase64IsRejected() {
        RedisChatCodec.decodeBody("%%%not-base64%%%");
    }

    @Test
    public void plainBodyKeepsItsColonsWhenRejoined() {
        // An older server publishes "sendFactionMessage:<id>:<text with colons>" unencoded.
        String[] fields = "sendFactionMessage:id:&e[Clan] Bob&7: &fhi: there".split(":");
        assertEquals("&e[Clan] Bob&7: &fhi: there", RedisChatCodec.joinFrom(fields, 2));
    }

    @Test
    public void joinFromPastTheEndGivesEmptyText() {
        String[] fields = {"action", "id"};
        assertEquals("", RedisChatCodec.joinFrom(fields, 2));
    }

    @Test
    public void truceActionsAreDistinctFromTheAllianceActions() {
        assertTrue(!RedisChatCodec.ACTION_TRUCE.equals("sendAllianceMessage"));
        assertTrue(!RedisChatCodec.ACTION_LOCALIZED_TRUCE.equals(RedisChatCodec.ACTION_LOCALIZED));
    }
}
