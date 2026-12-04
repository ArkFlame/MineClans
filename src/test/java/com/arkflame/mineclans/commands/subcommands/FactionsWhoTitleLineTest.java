package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The achievement title line in /f info: present when the clan has a title, and no blank line when it does not. */
public class FactionsWhoTitleLineTest {
    private static final String FORMAT = "header\n%discord%\n%achievement_title%\nfooter";

    @Test
    public void titleLineSitsWhereTheTokenIsWithItsOwnNewline() {
        String out = FactionsWhoCommand.applyTitleLine(FORMAT, "&6Title: &eReaper");

        assertEquals("header\n%discord%\n&6Title: &eReaper\nfooter", out);
    }

    @Test
    public void noTitleRemovesTheWholeLineSoNoBlankLineIsLeft() {
        String out = FactionsWhoCommand.applyTitleLine(FORMAT, "");

        assertEquals("header\n%discord%\nfooter", out);
    }

    @Test
    public void tokenWithoutNewlineIsStillReplaced() {
        assertEquals("a &6T b", FactionsWhoCommand.applyTitleLine("a %achievement_title% b", "&6T"));
        assertEquals("a  b", FactionsWhoCommand.applyTitleLine("a %achievement_title% b", ""));
    }
}
