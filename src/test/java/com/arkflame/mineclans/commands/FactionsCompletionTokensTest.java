package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/** Tab completion must see the same words as execute(), but the word being typed is always the last token. */
public class FactionsCompletionTokensTest {

    @Test
    public void bareSlashCompletesTopLevelFromAnEmptyWord() {
        assertArrayEquals(new String[] {""}, FactionsCommand.completionTokens(new String[] {""}));
    }

    @Test
    public void doubleSpaceBeforeTheWordIsIgnored() {
        assertArrayEquals(new String[] {"cl"}, FactionsCommand.completionTokens(new String[] {"", "cl"}));
    }

    @Test
    public void trailingSpaceKeepsAnEmptyNextWord() {
        assertArrayEquals(new String[] {"claim", ""}, FactionsCommand.completionTokens(new String[] {"claim", ""}));
    }

    @Test
    public void mixedCaseWordsAreKeptForTheCaseInsensitiveMatchers() {
        assertArrayEquals(new String[] {"CLAIM", "FI"}, FactionsCommand.completionTokens(new String[] {"", "CLAIM", "FI"}));
    }

    @Test
    public void noArgumentsStillGiveOneEmptyWord() {
        assertArrayEquals(new String[] {""}, FactionsCommand.completionTokens(new String[0]));
        assertArrayEquals(new String[] {""}, FactionsCommand.completionTokens(null));
    }
}
