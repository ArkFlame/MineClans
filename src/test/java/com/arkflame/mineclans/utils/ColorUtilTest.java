package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ColorUtilTest {

    @Test
    public void hexIsKeptAsRgbWhenSupported() {
        assertEquals("§x§f§f§0§0§0§0Red",
                ColorUtil.translate("<#ff0000>Red", true));
    }

    @Test
    public void hexFallsBackToNearestLegacyColorWithoutRgb() {
        assertEquals("§4Red", ColorUtil.translate("<#ff0000>Red", false));
        assertEquals("§2Go", ColorUtil.translate("&#00ff00Go", false));
    }

    @Test
    public void noRawHexOrGradientTagsSurviveWithoutRgb() {
        String out = ColorUtil.translate("<gradient:#ff0000:#00ff00>Clan</gradient> &#123456!", false);
        assertFalse(out.contains("<"));
        assertFalse(out.contains("#"));
        assertFalse(out.contains("gradient"));
        assertFalse(out.contains("§x"));
    }

    @Test
    public void legacyCodesPassThrough() {
        assertEquals("§aOn §lBold", ColorUtil.translate("&aOn &lBold", false));
    }

    @Test
    public void stripRemovesLegacyHexAndGradientForms() {
        assertEquals("Hello World!", ColorUtil.strip("&aHello &#ff00ffWorld<#00ff00>!§r"));
        assertEquals("Grad", ColorUtil.strip("<gradient:#ff0000:#00ff00>Grad</gradient>"));
        assertEquals("Red", ColorUtil.strip("§x§f§f§0§0§0§0Red"));
    }

    @Test
    public void stripLeavesPlainTextAlone() {
        assertEquals("Tom & Jerry", ColorUtil.strip("Tom & Jerry"));
        assertEquals("", ColorUtil.strip(""));
        assertNull(ColorUtil.strip(null));
    }

    @Test
    public void truncateCountsVisibleCharactersAndNeverSplitsACode() {
        String title = "§6Clan§a Alpha Beta";
        assertEquals("§6Clan§a Alp", ColorUtil.truncateVisible(title, 8));
        // Stopping at the limit drops the code that would follow, so no dangling section sign.
        assertEquals("§6Clan", ColorUtil.truncateVisible(title, 4));
        assertEquals("", ColorUtil.truncateVisible(title, 0));
        assertEquals("", ColorUtil.truncateVisible(null, 5));
    }

    @Test
    public void truncateKeepsRgbCodesIntact() {
        String rgb = "§x§f§f§0§0§0Hi there";
        assertEquals("§x§f§f§0§0§0Hi", ColorUtil.truncateVisible(rgb, 2));
    }

    @Test
    public void truncateDropsTrailingLoneSectionSign() {
        assertEquals("abc", ColorUtil.truncateVisible("abc§", 10));
    }
}
