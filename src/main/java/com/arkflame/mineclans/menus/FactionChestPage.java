package com.arkflame.mineclans.menus;

import java.util.Arrays;
import java.util.Objects;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.utils.ChestPageDecoding;
import com.arkflame.mineclans.utils.InventoryUtil;

public final class FactionChestPage implements InventoryHolder {
    public static final int STORAGE = 27;
    public static final int PREVIOUS = STORAGE + 2;
    public static final int NEXT = STORAGE + 6;
    private final Inventory inventory;
    private final Faction faction;
    private final int page;
    private String contents;
    private boolean corrupt;

    private FactionChestPage(Faction faction, int page, int pageCount) {
        this.faction = faction;
        this.page = page;
        inventory = Bukkit.createInventory(this, STORAGE + 9, text("menus.chest.title"));
        inventory.setItem(STORAGE + 4, new MenuItem(Material.PAPER, text("menus.chest.page",
                "%page%", String.valueOf(page + 1), "%pages%", String.valueOf(pageCount))));
        if (page > 0) inventory.setItem(PREVIOUS, new MenuItem(Material.ARROW, text("menus.chest.previous")));
        if (page + 1 < pageCount) inventory.setItem(NEXT, new MenuItem(Material.ARROW, text("menus.chest.next")));
    }

    /** Chest pages have no viewer, so they use the default language catalog. */
    private static String text(String key, String... placeholders) {
        ConfigWrapper messages = MineClans.getInstance().getMessages();
        return placeholders.length == 0 ? messages.getText(key) : messages.getText(key, placeholders);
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
        ChestPageDecoding.Result<ItemStack[]> decoded = ChestPageDecoding.decodeOrEmpty(data,
                InventoryUtil::itemStackArrayFromBase64, () -> new ItemStack[0]);
        if (decoded.isCorrupt()) {
            // The stored page is kept as-is; it is only replaced once a player actually moves items into it.
            MineClans.getInstance().getLogger().log(Level.WARNING, "Clan chest page " + page
                    + " of faction " + faction.getId() + " is unreadable; opening an empty page");
        }
        ItemStack[] items = decoded.getValue();
        for (int i = 0; i < STORAGE; i++) {
            inventory.setItem(i, i < items.length ? items[i] : null);
        }
        contents = data;
        corrupt = decoded.isCorrupt();
    }

    /** True when the stored data for this page could not be decoded and the view shows an empty page. */
    public boolean isCorrupt() {
        return corrupt;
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
