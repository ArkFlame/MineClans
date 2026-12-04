package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import com.arkflame.mineclans.commands.ChatAliasRules.Mode;

public class ChatAliasRulesTest {
    private static final Set<String> NO_BLOCKS = Collections.emptySet();
    private static final Set<String> DEFAULT_LIST = new HashSet<>(ChatAliasRules.DEFAULT_ALLOW_LIST);

    private static boolean smart(String word, String rest, boolean takesArguments) {
        return ChatAliasRules.dispatches(true, Mode.SMART, null, NO_BLOCKS, word, true, rest, takesArguments);
    }

    @Test
    public void smartModeRunsAnyKnownSubcommandTypedAlone() {
        for (String word : new String[] {"create", "join", "leave", "invite", "info", "who", "disband", "claim"}) {
            assertTrue(word, smart(word, null, true));
        }
        assertTrue("case does not matter", ChatAliasRules.dispatches(true, Mode.SMART, null, NO_BLOCKS, "CREATE",
                true, null, true));
    }

    @Test
    public void smartModeRunsKnownSubcommandWithArguments() {
        assertTrue(smart("create", "Alpha", true));
        assertTrue(smart("invite", "Steve", true));
    }

    @Test
    public void noArgumentSubcommandWithExtraWordsIsChat() {
        assertFalse("leave takes no arguments, so 'leave now' is chat", smart("leave", "now", false));
        assertTrue("leave alone still runs", smart("leave", null, false));
    }

    @Test
    public void unknownWordsAreChatInEveryMode() {
        for (Mode mode : Mode.values()) {
            assertFalse(mode + " unknown", ChatAliasRules.dispatches(true, mode, null, NO_BLOCKS, "hello", false, null,
                    true));
        }
    }

    @Test
    public void disabledSwitchSendsEveryLineToChat() {
        assertFalse(ChatAliasRules.dispatches(false, Mode.SMART, null, NO_BLOCKS, "create", true, "Alpha", true));
        assertFalse(ChatAliasRules.dispatches(false, Mode.ALLOW_LIST, null, NO_BLOCKS, "who", true, null, true));
    }

    @Test
    public void blockListAlwaysChatsEvenInSmartMode() {
        Set<String> blocked = new HashSet<>(Arrays.asList("kick", "leave"));
        assertFalse(ChatAliasRules.dispatches(true, Mode.SMART, null, blocked, "kick", true, "Steve", true));
        assertFalse(ChatAliasRules.dispatches(true, Mode.SMART, null, blocked, "LEAVE", true, null, false));
        assertTrue(ChatAliasRules.dispatches(true, Mode.SMART, null, blocked, "create", true, "Alpha", true));
    }

    @Test
    public void collisionEscapeSendsTheWordAfterChatToChat() {
        assertTrue(ChatAliasRules.isChatEscape("chat", "create"));
        assertFalse("a channel word keeps the channel switch", ChatAliasRules.isChatEscape("chat", "public"));
        assertFalse(ChatAliasRules.isChatEscape("chat", null));
        assertFalse(ChatAliasRules.isChatEscape("create", "chat"));
        assertFalse("the escape is never a subcommand", ChatAliasRules.dispatches(true, Mode.SMART, null, NO_BLOCKS,
                "chat", true, "create", true));
        assertTrue("a channel switch still dispatches", ChatAliasRules.dispatches(true, Mode.SMART, null, NO_BLOCKS,
                "chat", true, "f", true));
        assertTrue("/c chat alone dispatches", ChatAliasRules.dispatches(true, Mode.SMART, null, NO_BLOCKS, "chat",
                true, null, true));
    }

    @Test
    public void allowListModeRunsOnlyListedWords() {
        assertTrue(ChatAliasRules.dispatches(true, Mode.ALLOW_LIST, null, NO_BLOCKS, "who", true, null, false));
        assertFalse("create is not on the default list", ChatAliasRules.dispatches(true, Mode.ALLOW_LIST, null,
                NO_BLOCKS, "create", true, "Alpha", true));
        assertEquals(DEFAULT_LIST, new HashSet<>(ChatAliasRules.DEFAULT_ALLOW_LIST));
    }

    @Test
    public void configuredAllowListOverridesSmartMode() {
        Set<String> allowed = ChatAliasRules.allowList(Arrays.asList("who", "info"));
        assertTrue(ChatAliasRules.dispatches(true, Mode.SMART, allowed, NO_BLOCKS, "who", true, null, false));
        assertFalse("smart mode with a list only runs listed words", ChatAliasRules.dispatches(true, Mode.SMART,
                allowed, NO_BLOCKS, "create", true, "Alpha", true));
    }

    @Test
    public void emptyAllowListAllowsNothingInAnyMode() {
        Set<String> none = ChatAliasRules.allowList(Collections.emptyList());
        assertTrue(none.isEmpty());
        assertFalse(ChatAliasRules.dispatches(true, Mode.SMART, none, NO_BLOCKS, "who", true, null, false));
        assertFalse(ChatAliasRules.dispatches(true, Mode.ALLOW_LIST, none, NO_BLOCKS, "who", true, null, false));
    }

    @Test
    public void absentListsAreNullAndAbsentBlockListIsEmpty() {
        assertNull(ChatAliasRules.allowList(null));
        assertNull(ChatAliasRules.allowList("who"));
        assertTrue(ChatAliasRules.blockList(null).isEmpty());
    }

    @Test
    public void modeParsesSmartByDefaultAndAllowListLoosely() {
        assertEquals(Mode.SMART, Mode.parse(null));
        assertEquals(Mode.SMART, Mode.parse("smart"));
        assertEquals(Mode.SMART, Mode.parse("whatever"));
        assertEquals(Mode.ALLOW_LIST, Mode.parse("allow-list"));
        assertEquals(Mode.ALLOW_LIST, Mode.parse(" Allow_List "));
    }

    @Test
    public void configuredEntriesAreTrimmedLowerCasedAndBlanksDropped() {
        Set<String> parsed = ChatAliasRules.allowList(Arrays.asList(" Who ", "", "  ", "INFO", 7));
        assertEquals(new HashSet<>(Arrays.asList("who", "info", "7")), parsed);
    }

    @Test
    public void onlyTheTypedWordDecidesRoutingAndFAliasIsNotAffected() {
        assertTrue(FactionsCommand.routesToChat("c", true, false));
        assertFalse(FactionsCommand.routesToChat("c", true, true));
        assertFalse(FactionsCommand.routesToChat("c", false, false));
        assertFalse(FactionsCommand.routesToChat("f", true, false));
        assertFalse(FactionsCommand.routesToChat("clan", true, false));
    }
}
