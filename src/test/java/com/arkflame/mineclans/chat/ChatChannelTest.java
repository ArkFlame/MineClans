package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.api.results.ToggleChatResult.ToggleChatState;

public class ChatChannelTest {

    @Test
    public void parsesTheChannelArgumentsOfFChat() {
        assertEquals(ChatChannel.FACTION, ChatChannel.parse("f"));
        assertEquals(ChatChannel.ALLIANCE, ChatChannel.parse("A"));
        assertEquals(ChatChannel.TRUCE, ChatChannel.parse(" t "));
        assertEquals(ChatChannel.PUBLIC, ChatChannel.parse("public"));
        assertEquals(ChatChannel.FACTION, ChatChannel.parse("faction"));
    }

    @Test
    public void unknownOrBlankArgumentsParseToNull() {
        assertNull(ChatChannel.parse("x"));
        assertNull(ChatChannel.parse(""));
        assertNull(ChatChannel.parse(null));
    }

    @Test
    public void routesToTheStoredModeWhenChatIsOn() {
        assertEquals(ChatChannel.FACTION, ChatChannel.route(true, ToggleChatState.FACTION));
        assertEquals(ChatChannel.ALLIANCE, ChatChannel.route(true, ToggleChatState.ALLIANCE));
        assertEquals(ChatChannel.TRUCE, ChatChannel.route(true, ToggleChatState.TRUCE));
        assertEquals(ChatChannel.PUBLIC, ChatChannel.route(true, ToggleChatState.DISABLED));
        assertEquals(ChatChannel.PUBLIC, ChatChannel.route(true, ToggleChatState.NOT_IN_FACTION));
    }

    @Test
    public void everyLineStaysPublicWhenChatIsOff() {
        for (ToggleChatState state : ToggleChatState.values()) {
            assertEquals(ChatChannel.PUBLIC, ChatChannel.route(false, state));
        }
    }

    @Test
    public void nullModeIsPublic() {
        assertEquals(ChatChannel.PUBLIC, ChatChannel.route(true, null));
    }

    @Test
    public void stateRoundTripsForClanChannels() {
        for (ChatChannel channel : new ChatChannel[] {ChatChannel.FACTION, ChatChannel.ALLIANCE, ChatChannel.TRUCE}) {
            assertEquals(channel, ChatChannel.fromState(channel.toState()));
            assertTrue(channel.isClanChannel());
        }
        assertEquals(ToggleChatState.DISABLED, ChatChannel.PUBLIC.toState());
        assertFalse(ChatChannel.PUBLIC.isClanChannel());
    }

    @Test
    public void toggleCycleVisitsTruceBetweenAllianceAndOff() {
        assertEquals(ToggleChatState.ALLIANCE, ToggleChatState.FACTION.getNext());
        assertEquals(ToggleChatState.TRUCE, ToggleChatState.ALLIANCE.getNext());
        assertEquals(ToggleChatState.DISABLED, ToggleChatState.TRUCE.getNext());
        assertEquals(ToggleChatState.FACTION, ToggleChatState.DISABLED.getNext());
    }

    @Test
    public void keysMatchChatYmlSections() {
        assertEquals("faction", ChatChannel.FACTION.key());
        assertEquals("alliance", ChatChannel.ALLIANCE.key());
        assertEquals("truce", ChatChannel.TRUCE.key());
    }
}
