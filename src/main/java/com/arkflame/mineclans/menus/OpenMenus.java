package com.arkflame.mineclans.menus;

import java.util.Collection;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.menus.Menu;

/**
 * Closes the plugin's own menus when the state they show is no longer valid: a clan disbanded, or the configuration
 * reloaded and a feature may now be off. A menu that stays open would keep buy, upgrade and claim buttons working on
 * a clan that no longer exists or a feature that was switched off.
 *
 * <p>Every close is scheduled on the player's own thread, so it is safe on Folia. Bukkit closes inventories on quit by
 * itself, so quit needs no handling here.
 */
public final class OpenMenus {
    private OpenMenus() {
    }

    /** True for an inventory holder this plugin owns as a menu: a {@link Menu} or a clan chest page. */
    public static boolean isMenuHolder(InventoryHolder holder) {
        return holder instanceof Menu || holder instanceof FactionChestPage;
    }

    /** Closes the player's open plugin menu, including a claims menu, if one is open. Runs on the player's thread. */
    public static void closeFor(Player player) {
        if (player == null) {
            return;
        }
        MineClans plugin = MineClans.getInstance();
        boolean claimsOpen = plugin != null && plugin.getClaimsMenuListener() != null
                && plugin.getClaimsMenuListener().hasMenu(player);
        Inventory top = player.getOpenInventory() == null ? null : player.getOpenInventory().getTopInventory();
        if (claimsOpen || (top != null && isMenuHolder(top.getHolder()))) {
            player.closeInventory();
        }
    }

    /** Schedules {@link #closeFor} for each player, on that player's own thread. */
    public static void closeFor(Collection<? extends Player> players) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || players == null) {
            return;
        }
        for (Player player : players) {
            if (player != null) {
                MineClans.runForEntityLater(player, () -> closeFor(player), 1);
            }
        }
    }
}
