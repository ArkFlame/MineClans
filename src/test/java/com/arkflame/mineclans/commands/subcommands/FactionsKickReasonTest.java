package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.modernlib.commands.ModernArguments;

/** The optional {@code /f kick <player> [reason]} text. */
public class FactionsKickReasonTest {

    @Test
    public void reasonIsEverythingAfterThePlayerName() {
        ModernArguments args = new ModernArguments("f", new String[] {"kick", "Steve", "griefing", "the", "bank"});
        assertEquals("griefing the bank", FactionsKickCommand.reason(args));
    }

    @Test
    public void kickWithoutReasonHasEmptyReason() {
        assertEquals("", FactionsKickCommand.reason(new ModernArguments("f", new String[] {"kick", "Steve"})));
    }

    @Test
    public void colourCodesAreRemovedFromTheReason() {
        ModernArguments coded = new ModernArguments("f", new String[] {"kick", "Steve", "&4&lrude"});
        assertEquals("4lrude", FactionsKickCommand.reason(coded));
    }

    @Test
    public void reasonIsCappedAtTheMaximumLength() {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longText.append('x');
        }
        ModernArguments args = new ModernArguments("f", new String[] {"kick", "Steve", longText.toString()});
        assertEquals(FactionsKickCommand.MAX_REASON_LENGTH, FactionsKickCommand.reason(args).length());
    }
}
