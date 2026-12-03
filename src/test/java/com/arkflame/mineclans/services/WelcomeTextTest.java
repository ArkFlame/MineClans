package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.services.WelcomeService.Text;

public class WelcomeTextTest {

    @Test
    public void barSplitsTitleFromSubtitleAndBothAreTrimmed() {
        Text text = WelcomeService.parse("  Welcome  |  to the clan ");
        assertEquals("Welcome", text.title);
        assertEquals("to the clan", text.subtitle);
    }

    @Test
    public void titleWithoutBarHasEmptySubtitle() {
        Text text = WelcomeService.parse("Only a title");
        assertEquals("Only a title", text.title);
        assertEquals("", text.subtitle);
    }

    @Test
    public void onlyTheFirstBarSplits() {
        Text text = WelcomeService.parse("a|b|c");
        assertEquals("a", text.title);
        assertEquals("b|c", text.subtitle);
    }

    @Test
    public void emptyOrBlankTitleIsRejected() {
        assertNull(WelcomeService.parse(null));
        assertNull(WelcomeService.parse("   "));
        assertNull(WelcomeService.parse("|only a subtitle"));
    }

    @Test
    public void bothPartsMustFitTheLengthLimit() {
        assertTrue(WelcomeService.fits(new Text("abcd", "ef"), 4));
        assertFalse(WelcomeService.fits(new Text("abcde", "ef"), 4));
        assertFalse(WelcomeService.fits(new Text("abc", "efgh!"), 4));
    }

    @Test
    public void colourCodesAreStrippedWithoutTheColourPermission() {
        Text text = WelcomeService.parse("&aHi&#ff00ff there | <gradient:#f00:#00f>Sub</gradient>", false);
        assertEquals("Hi there", text.title);
        assertEquals("Sub", text.subtitle);
    }

    @Test
    public void colourCodesSurviveWithTheColourPermission() {
        Text text = WelcomeService.parse("&aHi|&cSub", true);
        assertEquals("&aHi", text.title);
        assertEquals("&cSub", text.subtitle);
    }

    @Test
    public void sectionSignsAreNeverStoredEvenWithTheColourPermission() {
        Text text = WelcomeService.parse("a§bc|d§", true);
        assertEquals("abc", text.title);
        assertEquals("d", text.subtitle);
    }

    @Test
    public void colourOnlyTitleIsRejectedBecauseItHasNoVisibleText() {
        assertNull(WelcomeService.parse("&a&r", true));
        assertNull(WelcomeService.parse("&a&r", false));
        assertEquals("Hi", WelcomeService.parse("&aHi", false).title);
    }

    @Test
    public void lengthLimitCountsVisibleCharactersOnly() {
        assertTrue(WelcomeService.fits(new Text("&aabcd", "&cef"), 4));
        assertFalse(WelcomeService.fits(new Text("&aabcde", "ef"), 4));
    }
}
