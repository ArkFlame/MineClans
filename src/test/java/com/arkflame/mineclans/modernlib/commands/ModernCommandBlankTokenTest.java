package com.arkflame.mineclans.modernlib.commands;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/** Bukkit hands over "/f  claim  fill" as blank-padded tokens; the subcommand must still be the first real token. */
public class ModernCommandBlankTokenTest {

    @Test
    public void leadingDoubleSpaceIsDropped() {
        assertArrayEquals(new String[] {"create", "x"}, ModernCommand.dropBlankTokens(new String[] {"", "create", "x"}));
    }

    @Test
    public void blankTokensAnywhereAreDropped() {
        assertArrayEquals(new String[] {"CLAIM", "fill"},
                ModernCommand.dropBlankTokens(new String[] {"", "CLAIM", "", " ", "fill", ""}));
    }

    @Test
    public void nullAndEmptyInputsBecomeNoArguments() {
        assertArrayEquals(new String[0], ModernCommand.dropBlankTokens(null));
        assertArrayEquals(new String[0], ModernCommand.dropBlankTokens(new String[0]));
    }
}
