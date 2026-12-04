package com.arkflame.mineclans.menus;

import static org.junit.Assert.assertFalse;

import java.lang.reflect.Proxy;

import org.bukkit.inventory.InventoryHolder;
import org.junit.Test;

/**
 * Which holders the lifecycle close treats as plugin menus. A Proxy holder stands in for a chest or a player's own
 * inventory: such holders must never be closed. Menu and FactionChestPage need a running server to construct, so the
 * positive case is covered by the listener code path rather than here.
 */
public class OpenMenusTest {

    private static InventoryHolder foreignHolder() {
        return (InventoryHolder) Proxy.newProxyInstance(OpenMenusTest.class.getClassLoader(),
                new Class<?>[] {InventoryHolder.class}, (proxy, method, args) -> null);
    }

    @Test
    public void noHolderIsAMenu() {
        assertFalse(OpenMenus.isMenuHolder(null));
    }

    @Test
    public void aForeignHolderIsNeverClosedAsAMenu() {
        assertFalse(OpenMenus.isMenuHolder(foreignHolder()));
    }
}
