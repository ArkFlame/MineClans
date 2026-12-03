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
}
