package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FactionNamingAdversarialTest {

    private static final String[] REJECTED = {
            null, "", " ", "ab", "abcdefghi", "a b c", "abc ", " abc", "ab\nc", "abc\u0000",
            "Ärger", "ＡＢＣ", "İstan", "&aabc", "&&&", "abc​", "a😀c",
            "a-b", "a_b", "a.b"
    };

    @Test
    public void malformedNamesAreRejectedByBothEntryPoints() {
        for (String name : REJECTED) {
            assertFalse(String.valueOf(name), FactionNamingUtil.isValidName(name));
            assertThrows(String.valueOf(name), IllegalArgumentException.class,
                    () -> FactionNamingUtil.checkName(name));
        }
        assertFalse(FactionNamingUtil.hasValidCharacters(null));
    }

    @Test
    public void lengthBoundariesAreInclusiveAtThreeAndEight() {
        assertTrue(FactionNamingUtil.isValidName("abc"));
        assertTrue(FactionNamingUtil.isValidName("Zz9Qk2Lm"));
        assertEquals(8, FactionNamingUtil.MAX_LENGTH);
        assertFalse(FactionNamingUtil.isValidName("Zz9Qk2Lmx"));
    }

    @Test
    public void blacklistIsCaseInsensitiveAndSurvivesRepeatedLetters() {
        assertFalse(FactionNamingUtil.isValidName("OwNeR"));
        assertFalse(FactionNamingUtil.isValidName("oowwner"));
        assertFalse(FactionNamingUtil.isValidName("MEGAsk"));
    }

    @Test
    public void asciiOnlyNamesWithDigitsAreAccepted() {
        assertTrue(FactionNamingUtil.isValidName("AbC123"));
        assertTrue(FactionNamingUtil.isValidName("123"));
    }
}
