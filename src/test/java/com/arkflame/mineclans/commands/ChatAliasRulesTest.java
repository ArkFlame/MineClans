package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ChatAliasRulesTest {
    private static final Set<String> ALLOWED = new HashSet<>(ChatAliasRules.allowList(null));

    @Test
    public void defaultAllowListIsTheReadOnlyAndNavigationWords() {
        assertEquals(new HashSet<>(Arrays.asList("help", "info", "who", "list", "top", "chat", "seen", "motd", "home",
                "bank", "upgrades", "perks", "claims", "map", "invites")), ALLOWED);
        for (String destructive : new String[] {"leave", "disband", "kick", "ban", "claim", "unclaim", "transfer"}) {
            assertFalse(destructive, ALLOWED.contains(destructive));
        }
    }

    @Test
    public void allowListedWordTypedAloneDispatches() {
        assertTrue(ChatAliasRules.dispatches(true, ALLOWED, "who", true, false, false));
        assertTrue(ChatAliasRules.dispatches(true, ALLOWED, "WHO", true, false, false));
    }

    @Test
    public void allowListedWordWithArgumentsDispatchesOnlyWhenTheSubcommandTakesArguments() {
        assertTrue(ChatAliasRules.dispatches(true, ALLOWED, "seen", true, true, true));
        assertFalse("info takes no arguments, so the rest is chat",
                ChatAliasRules.dispatches(true, ALLOWED, "info", true, true, false));
    }

    @Test
    public void wordsOutsideTheAllowListAlwaysChat() {
        for (String word : new String[] {"leave", "disband", "kick", "ban", "claim", "unclaim", "transfer", "create"}) {
            assertFalse(word, ChatAliasRules.dispatches(true, ALLOWED, word, true, false, true));
        }
    }

    @Test
    public void aListedWordThatIsNotARealCommandChats() {
        assertFalse(ChatAliasRules.dispatches(true, ALLOWED, "motd", false, false, false));
    }

    @Test
    public void disabledSwitchSendsEveryCLineToChat() {
        for (String word : ALLOWED) {
            assertFalse("disabled: " + word, ChatAliasRules.dispatches(false, ALLOWED, word, true, false, false));
        }
    }

    @Test
    public void missingAllowListUsesTheDefaultsAndAnEmptyListAllowsNothing() {
        assertEquals(ALLOWED, new HashSet<>(ChatAliasRules.allowList(null)));
        assertTrue(ChatAliasRules.allowList(Collections.emptyList()).isEmpty());
        assertFalse(ChatAliasRules.dispatches(true, ChatAliasRules.allowList(Collections.emptyList()), "who", true,
                false, false));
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
