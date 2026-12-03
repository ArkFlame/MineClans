package com.arkflame.mineclans.modernlib.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ChatColorsTest {
    @Test
    public void rendersLegacyAndBothHexForms() {
        assertEquals("§aLegacy §x§1§2§a§b§e§fHex §x§0§0§0§0§0§0Black",
                ChatColors.color("&aLegacy &#12ABEFHex <#000000>Black", true));
    }

    @Test
    public void interpolatesGradientAcrossVisibleCodePoints() {
        assertEquals("§x§f§f§0§0§0§0§lA§x§8§0§0§0§8§0§l😀§x§0§0§0§0§f§f§lZ",
                ChatColors.color("<gradient:#f00:#00f>&lA😀Z</gradient>", true));
    }

    @Test
    public void fallsBackToNearestLegacyColors() {
        assertEquals("§4Red §bCyan §0X§fY",
                ChatColors.color("&#aa0102Red <#55ffef>Cyan <gradient:#000000:#ffffff>XY</gradient>", false));
    }
}
