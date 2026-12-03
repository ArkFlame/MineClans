package com.arkflame.mineclans.menus;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.utils.InventoryUtil;

public final class FactionChestPage implements InventoryHolder {
    public static final int STORAGE = 27;
    public static final int PREVIOUS = STORAGE + 2;
    public static final int NEXT = STORAGE + 6;
    private final Inventory inventory;
    private final Faction faction;
    private final int page;
    private String contents;

    private FactionChestPage(Faction faction, int page, int pageCount) {
        this.faction = faction;
        this.page = page;
        inventory = Bukkit.createInventory(this, STORAGE + 9, "MineClans Chest");
        inventory.setItem(STORAGE + 4, new MenuItem(Material.PAPER, "&ePage " + (page + 1) + "/" + pageCount));
        if (page > 0) inventory.setItem(PREVIOUS, new MenuItem(Material.ARROW, "&ePrevious page"));
        if (page + 1 < pageCount) inventory.setItem(NEXT, new MenuItem(Material.ARROW, "&eNext page"));
    }

    /** True when {@code page} is a real page of a chest that has {@code pageCount} pages. */
    public static boolean isValidPage(int page, int pageCount) {
        return page >= 0 && page < pageCount;
    }

    public static void open(Player player, Faction faction, int page) {
        int count = faction.getChestPageCount();
        if (!isValidPage(page, count)) return;
        FactionChestPage view = new FactionChestPage(faction, page, count);
        view.load(faction.getChestPage(page));
        player.openInventory(view.inventory);
    }

    private void load(String data) {
        try {
            ItemStack[] items = data == null || data.isEmpty() ? null
                    : InventoryUtil.itemStackArrayFromBase64(data);
            for (int i = 0; i < STORAGE; i++) {
                inventory.setItem(i, items != null && i < items.length ? items[i] : null);
            }
            contents = data;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot load clan chest page " + page, error);
        }
    }

    public boolean refreshIfStale() {
        String latest = faction.getChestPage(page);
        if (Objects.equals(contents, latest)) return false;
        load(latest);
        return true;
    }

    public String snapshot() {
        contents = InventoryUtil.itemStackArrayToBase64(Arrays.copyOf(inventory.getContents(), STORAGE));
        faction.setChestPage(page, contents);
        return contents;
    }

    public Faction getFaction() {
        return faction;
    }

    public int getPage() {
        return page;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
