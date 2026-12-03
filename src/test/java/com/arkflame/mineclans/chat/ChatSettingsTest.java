package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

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
    public void defaultsAreNotConfiguredSoMessagesYmlIsTheFallback() {
        ChatSettings settings = ChatSettings.defaults();
        assertFalse(settings.configured(ChatChannel.FACTION));
        assertNull(settings.localizedFormat(ChatChannel.FACTION, "es"));
    }

    @Test
    public void globalTagUsesPlaceholderApiThenFallsBackToClanName() {
        ChatSettings settings = ChatSettings.defaults();
        assertTrue(settings.globalEnabled());
        assertEquals("%mineclans_prefix%", settings.globalClanTag());
        assertTrue(settings.globalFallbackTag().contains("{clan}"));
    }

    /** Fake chat.yml: keys are the dotted paths ChatSettings reads, values are strings or maps. */
    private static ChatSettings parse(String defaultLanguage, Object... pathsAndValues) {
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < pathsAndValues.length; i += 2) {
            values.put((String) pathsAndValues[i], pathsAndValues[i + 1]);
        }
        return ChatSettings.parse(values::get, defaultLanguage);
    }

    private static Map<String, Object> languages(String... codeAndText) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < codeAndText.length; i += 2) {
            map.put(codeAndText[i], codeAndText[i + 1]);
        }
        return map;
    }

    @Test
    public void plainPrefixAppliesToEveryLanguage() {
        ChatSettings settings = parse("en", "channels.faction.prefix", "&eClan ");
        assertEquals(ChatColors.color("&eClan "), settings.prefix(ChatChannel.FACTION, "es"));
        assertEquals(ChatColors.color("&eClan "), settings.prefix(ChatChannel.FACTION, null));
    }

    @Test
    public void mapPrefixPicksThePlayersLanguage() {
        ChatSettings settings = parse("en",
                "channels.alliance.prefix", languages("en", "&dAlly ", "es", "&dAliado "));
        assertEquals(ChatColors.color("&dAliado "), settings.prefix(ChatChannel.ALLIANCE, "es"));
        assertEquals(ChatColors.color("&dAlly "), settings.prefix(ChatChannel.ALLIANCE, "en"));
    }

    @Test
    public void unknownLanguageFallsBackToTheDefaultLanguage() {
        ChatSettings settings = parse("es",
                "channels.truce.prefix", languages("en", "&6Truce ", "es", "&6Tregua "));
        assertEquals(ChatColors.color("&6Tregua "), settings.prefix(ChatChannel.TRUCE, "fr"));
        assertEquals(ChatColors.color("&6Tregua "), settings.prefix(ChatChannel.TRUCE, null));
    }

    @Test
    public void mapWithoutTheLanguageOrTheDefaultStillGivesAUsableValue() {
        ChatSettings settings = parse("en", "channels.faction.prefix", languages("fr", "&eClan "));
        assertEquals(ChatColors.color("&eClan "), settings.prefix(ChatChannel.FACTION, "es"));
    }

    @Test
    public void localizedFormatIsNullWhenChatYmlHasNoEntryForTheChannel() {
        ChatSettings settings = parse("en", "channels.alliance.prefix", "&dAlly ");
        // Alliance is configured, faction is not: faction must fall back to messages.yml.
        assertNull(settings.localizedFormat(ChatChannel.FACTION, "es"));
        assertEquals(ChatColors.color("{prefix}[{clan}] {role}{player}&7: &f{message}"),
                settings.localizedFormat(ChatChannel.ALLIANCE, "es"));
    }

    @Test
    public void localizedFormatUsesThePrefixOnlyChannelDefaultFormat() {
        ChatSettings settings = parse("en", "channels.faction.prefix", "&eClan ");
        assertTrue(settings.configured(ChatChannel.FACTION));
        assertEquals(ChatColors.color("{prefix}{role}{player}&7: &f{message}"),
                settings.localizedFormat(ChatChannel.FACTION, "es"));
    }

    @Test
    public void languageCodesAreCaseAndWhitespaceInsensitive() {
        ChatSettings settings = parse("en", "channels.faction.prefix", languages(" ES ", "&eClan ES"));
        assertEquals(ChatColors.color("&eClan ES"), settings.prefix(ChatChannel.FACTION, "es"));
    }

    @Test
    public void formatMapSelectsByLanguageAndFallsBackToDefault() {
        String spanish = "{prefix}{role}{player}&7: &f{message} (es)";
        String english = "{prefix}{role}{player}&7: &f{message}";
        ChatSettings settings = parse("en", "channels.faction.format", languages("en", english, "es", spanish));
        assertEquals(ChatColors.color(spanish), settings.format(ChatChannel.FACTION, "es"));
        assertEquals(ChatColors.color(english), settings.format(ChatChannel.FACTION, "fr"));
        assertEquals(ChatColors.color(english), settings.format(ChatChannel.FACTION));
        assertEquals(ChatColors.color(spanish), settings.localizedFormat(ChatChannel.FACTION, "es"));
    }

    @Test
    public void formatStringIsUsedForEveryLanguage() {
        ChatSettings settings = parse("en", "channels.faction.format", "{prefix}{player}: {message}");
        assertEquals(ChatColors.color("{prefix}{player}: {message}"), settings.format(ChatChannel.FACTION, "es"));
    }

    @Test
    public void publicChannelNeverHasChatYmlText() {
        ChatSettings settings = parse("en", "channels.faction.prefix", "&eClan ");
        assertNull(settings.localizedFormat(ChatChannel.PUBLIC, "es"));
        assertFalse(settings.configured(ChatChannel.PUBLIC));
        assertEquals("", settings.format(ChatChannel.PUBLIC, "es"));
        assertEquals("", settings.prefix(ChatChannel.PUBLIC, "es"));
    }

    @Test
    public void globalEnabledAcceptsBooleanOrTextAndDefaultsToTrue() {
        assertFalse(parse("en", "global.enabled", false).globalEnabled());
        assertFalse(parse("en", "global.enabled", "false").globalEnabled());
        assertTrue(parse("en").globalEnabled());
    }
}
