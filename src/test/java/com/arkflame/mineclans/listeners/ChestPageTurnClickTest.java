package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.bukkit.event.inventory.ClickType;
import org.junit.Test;

/** Which clicks may turn a clan chest page. Only the plain left and right clicks. */
public class ChestPageTurnClickTest {
    @Test
    public void plainLeftAndRightTurnThePage() {
        assertTrue(InventoryClickListener.turnsPage(ClickType.LEFT));
        assertTrue(InventoryClickListener.turnsPage(ClickType.RIGHT));
    }

    @Test
    public void shiftDoubleMiddleDropAndNumberKeyDoNotTurnThePage() {
        assertFalse(InventoryClickListener.turnsPage(ClickType.SHIFT_LEFT));
        assertFalse(InventoryClickListener.turnsPage(ClickType.SHIFT_RIGHT));
        assertFalse(InventoryClickListener.turnsPage(ClickType.DOUBLE_CLICK));
        assertFalse(InventoryClickListener.turnsPage(ClickType.MIDDLE));
        assertFalse(InventoryClickListener.turnsPage(ClickType.DROP));
        assertFalse(InventoryClickListener.turnsPage(ClickType.NUMBER_KEY));
    }
}
