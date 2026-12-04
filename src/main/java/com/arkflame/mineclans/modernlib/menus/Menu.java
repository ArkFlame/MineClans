package com.arkflame.mineclans.modernlib.menus;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

public class Menu implements InventoryHolder {
    private Inventory inventory;
    private Map<Integer, MenuItem> items = new HashMap<>();

    public Menu(String title, int rows) {
        this.inventory = Bukkit.createInventory(this, 9 * rows, ChatColors.color(title));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /**
     * When true, only a plain left or right click runs an item's action. Shift, double, number-key, middle and drop
     * clicks are still cancelled by the listener but do nothing else. Off by default, so other menus keep their
     * behaviour; a menu that changes state on a click opts in.
     */
    public boolean plainClicksOnly() {
        return false;
    }

    public void openInventory(Player player) {
        player.openInventory(inventory);
    }

    public void setItem(int slot, MenuItem item) {
        item.setMenu(this, slot);
        inventory.setItem(slot, item);
        items.put(slot, item);
    }

    public MenuItem getItem(int slot) {
        return items.getOrDefault(slot, null);
    }

    /** Empties a slot in both the inventory and the click table, so a click there does nothing. */
    public void removeItem(int slot) {
        inventory.setItem(slot, null);
        items.remove(slot);
    }

    public int getSize() {
        return inventory.getSize();
    }

    public void setBackground(Material material, short data, String displayName, String... lore) {
        MenuItem item = new MenuItem(material, 1, data, displayName, lore);
        for (int i = 0; i < getSize(); i++) {
            if (getItem(i) == null) {
                setItem(i, item);
            }
        }
    }
}