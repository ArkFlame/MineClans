package com.arkflame.mineclans.listeners;

import java.util.Objects;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.menus.FactionChestPage;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.InventoryUtil;

public class InventoryClickListener implements Listener {
    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)
                || !(event.getInventory().getHolder() instanceof FactionChestPage)) return;
        Player player = (Player) event.getWhoClicked();
        FactionChestPage view = (FactionChestPage) event.getInventory().getHolder();
        Faction faction = view.getFaction();
        MineClans plugin = MineClans.getInstance();
        MineClansAPI api = plugin.getAPI();
        int raw = event.getRawSlot();
        boolean top = raw >= 0 && raw < view.getInventory().getSize();
        ClickType click = event.getClick();
        if (!top && !event.isShiftClick() && click != ClickType.DOUBLE_CLICK) return;
        event.setCancelled(true);

        if (top && raw >= FactionChestPage.STORAGE) {
            // Page arrows turn the page only on a plain click; other click types are cancelled above and do nothing.
            if (!turnsPage(click)) return;
            int target = raw == FactionChestPage.PREVIOUS ? view.getPage() - 1
                    : raw == FactionChestPage.NEXT ? view.getPage() + 1 : -1;
            if (FactionChestPage.isValidPage(target, faction.getChestPageCount())) {
                MineClans.runForEntityLater(player, () -> {
                    if (canEdit(player, api, view)) FactionChestPage.open(player, faction, target);
                }, 1);
            }
            return;
        }
        Inventory source = event.getClickedInventory();
        if (source == null || !canEdit(player, api, view) || view.refreshIfStale()
                || (click != ClickType.LEFT && click != ClickType.RIGHT && !event.isShiftClick())) return;
        int slot = event.getSlot();
        ItemStack current = copy(source.getItem(slot));
        ItemStack cursor = copy(player.getItemOnCursor());
        MineClans.runAsync(() -> {
            if (!api.startChestUpdate(faction)) return;
            Runnable release = () -> api.endChestUpdate(faction, view.getPage(), null);
            plugin.getSchedulerProvider().runTaskForEntity(player, () -> {
                String snapshot = null;
                try {
                    if (!canEdit(player, api, view) || faction.isReceivedSubDuringUpdate() || view.refreshIfStale()
                            || !Objects.equals(current, copy(source.getItem(slot)))
                            || !Objects.equals(cursor, copy(player.getItemOnCursor()))) return;
                    boolean modified;
                    if (click.isShiftClick()) {
                        Inventory destination = top ? player.getInventory() : view.getInventory();
                        modified = shift(source, slot, current, destination, top ? 36 : FactionChestPage.STORAGE);
                    } else {
                        modified = click(player, source, slot, current, cursor, click == ClickType.RIGHT);
                    }
                    if (modified) snapshot = view.snapshot();
                } finally {
                    api.endChestUpdate(faction, view.getPage(), snapshot);
                }
            }, release, 1);
        });
    }

    /** Pure: only a plain left or right click may turn a chest page. */
    static boolean turnsPage(ClickType click) {
        return click == ClickType.LEFT || click == ClickType.RIGHT;
    }

    private boolean canEdit(Player player, MineClansAPI api, FactionChestPage view) {
        if (!player.isOnline() || InventoryUtil.getTopInventory(player).getHolder() != view
                || view.getPage() >= view.getFaction().getChestPageCount()) return false;
        FactionPlayer profile = api.getFactionPlayer(player);
        return profile != null && profile.getFaction() == view.getFaction()
                && !profile.getRank().isLowerThan(Rank.MEMBER);
    }

    private boolean click(Player player, Inventory inventory, int slot, ItemStack current, ItemStack cursor, boolean right) {
        if (current == null && cursor == null) return false;
        if (cursor == null) {
            int amount = right ? (current.getAmount() + 1) / 2 : current.getAmount();
            player.setItemOnCursor(withAmount(current, amount));
            inventory.setItem(slot, withAmount(current, current.getAmount() - amount));
        } else if (current == null || current.isSimilar(cursor)) {
            int count = current == null ? 0 : current.getAmount();
            int move = Math.min(right ? 1 : cursor.getAmount(), cursor.getMaxStackSize() - count);
            if (move <= 0) return false;
            inventory.setItem(slot, withAmount(cursor, count + move));
            player.setItemOnCursor(withAmount(cursor, cursor.getAmount() - move));
        } else {
            inventory.setItem(slot, cursor);
            player.setItemOnCursor(current);
        }
        return true;
    }

    private boolean shift(Inventory source, int slot, ItemStack current, Inventory destination, int limit) {
        if (current == null) return false;
        int remaining = current.getAmount();
        for (int i = 0; i < limit && remaining > 0; i++) {
            ItemStack target = copy(destination.getItem(i));
            if (target != null && !target.isSimilar(current)) continue;
            int count = target == null ? 0 : target.getAmount();
            int move = Math.min(remaining, current.getMaxStackSize() - count);
            if (move <= 0) continue;
            destination.setItem(i, withAmount(current, count + move));
            remaining -= move;
        }
        if (remaining == current.getAmount()) return false;
        source.setItem(slot, withAmount(current, remaining));
        return true;
    }

    private ItemStack copy(ItemStack stack) {
        return stack == null || stack.getType() == Material.AIR || stack.getAmount() <= 0 ? null : stack.clone();
    }

    private ItemStack withAmount(ItemStack stack, int amount) {
        if (amount <= 0) return null;
        ItemStack copy = stack.clone();
        copy.setAmount(amount);
        return copy;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof FactionChestPage
                && event.getRawSlots().stream().anyMatch(slot -> slot < event.getInventory().getSize())) {
            event.setCancelled(true);
        }
    }
}
