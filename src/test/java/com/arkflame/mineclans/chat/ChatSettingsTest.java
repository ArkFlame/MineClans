package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;

public class ChatSettingsTest {

    @Test
    public void defaultRoleSymbolsMatchTheBundledChatYml() {
        ChatSettings settings = ChatSettings.defaults();
        assertEquals("**", settings.roleSymbol(Rank.LEADER));
        assertEquals("*", settings.roleSymbol(Rank.COLEADER));
        assertEquals("", settings.roleSymbol(Rank.MEMBER));
        assertEquals("", settings.roleSymbol(null));
    }

    @Test
    public void clanChannelsHaveDistinctPrefixesAndPlaceholders() {
        ChatSettings settings = ChatSettings.defaults();
        String faction = settings.prefix(ChatChannel.FACTION);
        String alliance = settings.prefix(ChatChannel.ALLIANCE);
        String truce = settings.prefix(ChatChannel.TRUCE);
        assertTrue(faction.contains("[Clan]"));
        assertTrue(alliance.contains("[Alliance]"));
        assertTrue(truce.contains("[Truce]"));
        assertFalse(faction.equals(alliance) || alliance.equals(truce));

        for (ChatChannel channel : new ChatChannel[] {ChatChannel.FACTION, ChatChannel.ALLIANCE, ChatChannel.TRUCE}) {
            String format = settings.format(channel);
            assertTrue(format.contains("{prefix}"));
            assertTrue(format.contains("{role}"));
            assertTrue(format.contains("{player}"));
            assertTrue(format.contains("{message}"));
        }
    }

    @Test
    public void publicChannelHasNoClanFormat() {
        assertEquals("", ChatSettings.defaults().format(ChatChannel.PUBLIC));
    }

    @Test
    public void globalTagUsesPlaceholderApiThenFallsBackToClanName() {
        ChatSettings settings = ChatSettings.defaults();
        assertTrue(settings.globalEnabled());
        assertEquals("%mineclans_prefix%", settings.globalClanTag());
        assertTrue(settings.globalFallbackTag().contains("{clan}"));
    }
}
