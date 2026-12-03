package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FactionChestPageTest {
    @Test
    public void onlyPagesBelowTheUpgradedCountAreValid() {
        assertTrue(FactionChestPage.isValidPage(0, 1));
        assertFalse(FactionChestPage.isValidPage(1, 1));
        assertTrue(FactionChestPage.isValidPage(2, 3));
        assertFalse(FactionChestPage.isValidPage(3, 3));
    }

    @Test
    public void negativePagesAreNeverValid() {
        assertFalse(FactionChestPage.isValidPage(-1, 3));
        assertFalse(FactionChestPage.isValidPage(-1, 0));
    }

    @Test
    public void navigationSlotsStayOutsideTheStorageGrid() {
        assertTrue(FactionChestPage.PREVIOUS >= FactionChestPage.STORAGE);
        assertTrue(FactionChestPage.NEXT >= FactionChestPage.STORAGE);
        assertTrue(FactionChestPage.NEXT < FactionChestPage.STORAGE + 9);
    }

    @Test
    public void pageButtonsAreSymmetricAroundThePageIndicator() {
        int indicator = FactionChestPage.STORAGE + 4;
        assertEquals(indicator - FactionChestPage.PREVIOUS, FactionChestPage.NEXT - indicator);
        // Both buttons sit on the same bottom row as the indicator.
        assertEquals((FactionChestPage.PREVIOUS - FactionChestPage.STORAGE) / 9,
                (FactionChestPage.NEXT - FactionChestPage.STORAGE) / 9);
    }
}
