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
}
