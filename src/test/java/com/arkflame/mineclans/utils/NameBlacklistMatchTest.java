package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import com.arkflame.mineclans.utils.FactionNamingUtil.Match;

public class NameBlacklistMatchTest {

    @After
    public void restoreDefault() {
        FactionNamingUtil.configure("contains");
    }

    @Test
    public void containsModeBlocksTheWordAnywhereSoModelIsRefused() {
        assertTrue(FactionNamingUtil.isBlacklisted("Model", Match.CONTAINS));
        assertTrue(FactionNamingUtil.isBlacklisted("mod", Match.CONTAINS));
        assertTrue(FactionNamingUtil.isBlacklisted("xmodx", Match.CONTAINS));
    }

    @Test
    public void wordModeAllowsModelButStillBlocksModAsAWord() {
        assertFalse(FactionNamingUtil.isBlacklisted("Model", Match.WORD));
        assertFalse(FactionNamingUtil.isBlacklisted("modx", Match.WORD));
        assertTrue(FactionNamingUtil.isBlacklisted("mod", Match.WORD));
        assertTrue(FactionNamingUtil.isBlacklisted("super-mod", Match.WORD));
        assertTrue(FactionNamingUtil.isBlacklisted("mod_x", Match.WORD));
    }

    @Test
    public void exactModeOnlyBlocksWholeNames() {
        assertFalse(FactionNamingUtil.isBlacklisted("Model", Match.EXACT));
        assertFalse(FactionNamingUtil.isBlacklisted("mods", Match.EXACT));
        assertTrue(FactionNamingUtil.isBlacklisted("mod", Match.EXACT));
        assertTrue(FactionNamingUtil.isBlacklisted("MOD", Match.EXACT));
        assertTrue(FactionNamingUtil.isBlacklisted("moood", Match.EXACT));
        assertFalse(FactionNamingUtil.isBlacklisted("mod\n", Match.EXACT));
    }

    @Test
    public void configuredModeDrivesTheDefaultEntryPoint() {
        FactionNamingUtil.configure("word");
        assertEquals(Match.WORD, FactionNamingUtil.currentMatch());
        assertFalse(FactionNamingUtil.isBlacklisted("Model"));
        FactionNamingUtil.configure("exact");
        assertFalse(FactionNamingUtil.isBlacklisted("Model"));
        assertTrue(FactionNamingUtil.isBlacklisted("mod"));
        FactionNamingUtil.configure("contains");
        assertTrue(FactionNamingUtil.isBlacklisted("Model"));
    }

    @Test
    public void unknownOrMissingModesFallBackToContains() {
        assertEquals(Match.WORD, Match.parse(" Word "));
        assertEquals(Match.EXACT, Match.parse("EXACT"));
        assertEquals(Match.CONTAINS, Match.parse("bogus"));
        assertEquals(Match.CONTAINS, Match.parse(""));
        assertEquals(Match.CONTAINS, Match.parse(null));
    }

    @Test
    public void nullTextIsNeverBlacklisted() {
        assertFalse(FactionNamingUtil.isBlacklisted(null, Match.CONTAINS));
        assertFalse(FactionNamingUtil.isBlacklisted(null, Match.EXACT));
    }
}
