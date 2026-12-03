package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.services.ClanTagRules.Problem;

public class ClanTagRulesTest {
    private static final int MIN = ClanTagRules.DEFAULT_MIN_LENGTH;
    private static final int MAX = ClanTagRules.DEFAULT_MAX_LENGTH;

    @Test
    public void tagsOfTwoToFiveVisibleCharactersAreAccepted() {
        assertEquals(Problem.NONE, ClanTagRules.problem("AB", false, MIN, MAX));
        assertEquals(Problem.NONE, ClanTagRules.problem("Ab12Z", false, MIN, MAX));
    }

    @Test
    public void lengthIsCountedInVisibleCharacters() {
        assertEquals(Problem.TOO_SHORT, ClanTagRules.problem("A", false, MIN, MAX));
        assertEquals(Problem.TOO_LONG, ClanTagRules.problem("ABCDEF", false, MIN, MAX));
        // Colour codes cost nothing: five visible letters with a code in front are still fine.
        assertEquals(Problem.NONE, ClanTagRules.problem("&a&lABCDE", true, MIN, MAX));
        assertEquals(Problem.TOO_LONG, ClanTagRules.problem("&a&lABCDEF", true, MIN, MAX));
    }

    @Test
    public void colourCodesAreStoredOnlyWhenAllowed() {
        assertEquals("&a&lAB", ClanTagRules.store("&a&lAB", true));
        assertEquals("AB", ClanTagRules.store("&a&lAB", false));
        assertEquals(Problem.NONE, ClanTagRules.problem("&a&lAB", false, MIN, MAX));
    }

    @Test
    public void onlyLettersAndDigitsAreAllowed() {
        assertEquals(Problem.BAD_CHARACTERS, ClanTagRules.problem("A-B", false, MIN, MAX));
        assertEquals(Problem.BAD_CHARACTERS, ClanTagRules.problem("A B", false, MIN, MAX));
        assertEquals(Problem.EMPTY, ClanTagRules.problem("   ", false, MIN, MAX));
    }

    @Test
    public void blacklistedWordsAreRefusedLikeClanNames() {
        assertEquals(Problem.BLACKLISTED, ClanTagRules.problem("PUTA", false, MIN, MAX));
        assertEquals(Problem.BLACKLISTED, ClanTagRules.problem("mEga", false, MIN, MAX));
    }

    @Test
    public void uniquenessIsCaseInsensitiveAndIgnoresColour() {
        assertEquals(ClanTagRules.uniqueKey("ab"), ClanTagRules.uniqueKey("AB"));
        assertEquals(ClanTagRules.uniqueKey("&cAb"), ClanTagRules.uniqueKey("aB"));
    }

    @Test
    public void customLengthLimitsApply() {
        assertEquals(Problem.TOO_SHORT, ClanTagRules.problem("AB", false, 3, 4));
        assertEquals(Problem.TOO_LONG, ClanTagRules.problem("ABCDE", false, 3, 4));
        assertEquals(Problem.NONE, ClanTagRules.problem("ABC", false, 3, 4));
    }
}
