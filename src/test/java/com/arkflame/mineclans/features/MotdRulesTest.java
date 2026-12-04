package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;

public class MotdRulesTest {

    @Test
    public void obfuscationCodesAreRemovedInBothForms() {
        assertEquals("Hello world", MotdRules.sanitize("&kHello &kworld"));
        assertEquals("Hello", MotdRules.sanitize("&KHello"));
        // A pasted section sign is removed by the colour utility, so it cannot smuggle an obfuscation code through.
        assertEquals("kHi", MotdRules.sanitize("§kHi"));
    }

    @Test
    public void jsonComponentBracesAreStripped() {
        String clean = MotdRules.sanitize("{\"text\":\"hi\",\"clickEvent\":{\"action\":\"run_command\"}}");
        assertFalse(clean.contains("{"));
        assertFalse(clean.contains("}"));
        assertTrue(clean.contains("clickEvent"));
    }

    @Test
    public void clickHoverAndOtherMiniMessageTagsAreStripped() {
        assertEquals("Visit here now", MotdRules.sanitize("Visit <click:open_url:http://x.y>here</click> now"));
        assertEquals("Hover me", MotdRules.sanitize("<hover:show_text:'x'>Hover me</hover>"));
        assertEquals("Plain", MotdRules.sanitize("<insertion:abc>Plain</insertion>"));
    }

    @Test
    public void nullAndBlankInputsAreHandled() {
        assertNull(MotdRules.sanitize(null));
        assertEquals("", MotdRules.sanitize("   "));
    }

    @Test
    public void renderCapsTheVisibleLengthNotTheRawLength() {
        // Colour codes cost nothing: "&a" pairs are invisible, so a short visible text survives a small cap.
        assertEquals(5, MotdRules.visibleLength(MotdRules.render("&aHe&bllo", 5, true).replaceAll("§.", "")));
        assertTrue(MotdRules.visibleLength(MotdRules.render("abcdefghij", 4, true)) <= 4);
    }

    @Test
    public void hexColoursAreKeptOnRgbServersAndFallBackOnOldServers() {
        String modern = MotdRules.render("&#FF0000Red", 120, true);
        assertTrue("1.16+ keeps the RGB form: " + modern, modern.contains("§x"));
        String legacy = MotdRules.render("&#FF0000Red", 120, false);
        assertFalse("1.8 must not receive RGB codes: " + legacy, legacy.contains("§x"));
        assertTrue(legacy.endsWith("Red"));
    }

    @Test
    public void lengthIsJudgedOnVisibleText() {
        assertEquals(3, MotdRules.visibleLength("&a&bAbc"));
        assertEquals(0, MotdRules.visibleLength("&k"));
    }

    @Test
    public void maxLengthFallsBackToTheDefaultAndIsBounded() {
        assertEquals(120, MotdRules.maxLength(null));
        assertEquals(120, MotdRules.maxLength("big"));
        assertEquals(40, MotdRules.maxLength(40));
        assertEquals(1, MotdRules.maxLength(-5));
        assertEquals(256, MotdRules.maxLength(9000));
    }

    @Test
    public void joinDelayIsBoundedBetweenZeroAndOneMinute() {
        assertEquals(40L, MotdRules.joinDelayTicks(null));
        assertEquals(0L, MotdRules.joinDelayTicks(-3));
        assertEquals(20L, MotdRules.joinDelayTicks(20));
        assertEquals(1200L, MotdRules.joinDelayTicks(99999));
    }

    @Test
    public void throttleConvertsSecondsAndRejectsRejoinSpam() {
        long window = MotdRules.throttleMillis(300);
        assertEquals(300_000L, window);
        assertEquals(0L, MotdRules.throttleMillis(-1));
        assertFalse(MotdRules.throttled(null, 1_000L, window));
        assertTrue(MotdRules.throttled(1_000L, 2_000L, window));
        assertFalse(MotdRules.throttled(1_000L, 1_000L + window, window));
        assertFalse("zero seconds never throttles", MotdRules.throttled(1_000L, 1_000L, 0L));
    }

    @Test
    public void showOnJoinNeedsEnabledFlagAndText() {
        assertTrue(MotdRules.showOnJoin(true, true, "Welcome"));
        assertFalse(MotdRules.showOnJoin(false, true, "Welcome"));
        assertFalse(MotdRules.showOnJoin(true, false, "Welcome"));
        assertFalse(MotdRules.showOnJoin(true, true, null));
        assertFalse(MotdRules.showOnJoin(true, true, "  "));
    }

    @Test
    public void whoMaySetParsesARankAndDefaultsToModerator() {
        assertEquals(Rank.LEADER, MotdRules.whoMaySet("leader"));
        assertEquals(Rank.COLEADER, MotdRules.whoMaySet(" COLEADER "));
        assertEquals(Rank.MEMBER, MotdRules.whoMaySet("member"));
        assertEquals(Rank.MODERATOR, MotdRules.whoMaySet(null));
        assertEquals(Rank.MODERATOR, MotdRules.whoMaySet("everyone"));
    }
}
