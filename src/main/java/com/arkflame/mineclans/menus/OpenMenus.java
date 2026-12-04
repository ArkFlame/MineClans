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
 *
 * <p>All server access goes through {@link Host}, so the close paths run in unit tests with fakes.
 */
public final class OpenMenus {

    /** The server calls the close paths need. The production host is {@link #serverHost()}. */
    public interface Host {
        /** True for an inventory holder this plugin owns as a menu. */
        boolean isPluginMenu(InventoryHolder holder);

        /** True when the player has a claims menu open, which is tracked outside the inventory. */
        boolean hasClaimsMenu(Player player);

        /** The holder of the player's top inventory, or null when none is open. */
        InventoryHolder topHolder(Player player);

        void closeInventory(Player player);

        /** Runs the task on the player's own thread, a tick later. */
        void runOnPlayerThread(Player player, Runnable task);
    }

    private static final Host SERVER = new Host() {
        @Override
        public boolean isPluginMenu(InventoryHolder holder) {
            return OpenMenus.isMenuHolder(holder);
        }

        @Override
        public boolean hasClaimsMenu(Player player) {
            MineClans plugin = MineClans.getInstance();
            return plugin != null && plugin.getClaimsMenuListener() != null
                    && plugin.getClaimsMenuListener().hasMenu(player);
        }

        @Override
        public InventoryHolder topHolder(Player player) {
            if (player.getOpenInventory() == null) {
                return null;
            }
            Inventory top = player.getOpenInventory().getTopInventory();
            return top == null ? null : top.getHolder();
        }

        @Override
        public void closeInventory(Player player) {
            player.closeInventory();
        }

        @Override
        public void runOnPlayerThread(Player player, Runnable task) {
            MineClans.runForEntityLater(player, task, 1);
        }
    };

    private OpenMenus() {
    }

    /** The host that talks to the real server. */
    public static Host serverHost() {
        return SERVER;
    }

    /** True for an inventory holder this plugin owns as a menu: a {@link Menu} or a clan chest page. */
    public static boolean isMenuHolder(InventoryHolder holder) {
        return holder instanceof Menu || holder instanceof FactionChestPage;
    }

    /** Closes the player's open plugin menu, including a claims menu, if one is open. Runs on the player's thread. */
    public static void closeFor(Player player) {
        closeFor(SERVER, player);
    }

    /** Closes the player's menu now, through {@code host}. */
    static void closeFor(Host host, Player player) {
        if (player == null) {
            return;
        }
        boolean claimsOpen = host.hasClaimsMenu(player);
        InventoryHolder top = host.topHolder(player);
        if (claimsOpen || (top != null && host.isPluginMenu(top))) {
            host.closeInventory(player);
        }
    }

    /** Schedules {@link #closeFor} for each player, on that player's own thread. */
    public static void closeFor(Collection<? extends Player> players) {
        if (MineClans.getInstance() == null) {
            return;
        }
        closeFor(SERVER, players);
    }

    /** Schedules a close for each player's menu after a configuration reload. */
    public static void closeAllForReload(Collection<? extends Player> onlinePlayers) {
        closeFor(onlinePlayers);
    }

    /** Schedules {@link #closeFor(Host, Player)} for each player, once each, on that player's own thread. */
    static void closeFor(Host host, Collection<? extends Player> players) {
        if (players == null) {
            return;
        }
        for (Player player : players) {
            if (player != null) {
                host.runOnPlayerThread(player, () -> closeFor(host, player));
            }
        }
    }
}
