package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.models.Faction;

/** Closes the open menus of every online member when their clan disbands. See {@link OpenMenus}. */
public final class MenuLifecycleListener implements Listener {
    private final Function<UUID, Player> onlinePlayers;
    private final OpenMenus.Host host;

    public MenuLifecycleListener() {
        this(Bukkit::getPlayer, OpenMenus.serverHost());
    }

    /** Test seam: the player lookup and the menu host replace the server. */
    MenuLifecycleListener(Function<UUID, Player> onlinePlayers, OpenMenus.Host host) {
        this.onlinePlayers = onlinePlayers;
        this.host = host;
    }

    @EventHandler
    public void onDisband(FactionDisbandEvent event) {
        closeMenusOfMembers(event.getFaction());
    }

    /** Schedules a menu close for every online member of the clan. Offline members have no menu to close. */
    void closeMenusOfMembers(Faction faction) {
        if (faction == null) {
            return;
        }
        List<Player> online = new ArrayList<>();
        for (UUID memberId : faction.getMembers()) {
            Player player = onlinePlayers.apply(memberId);
            if (player != null) {
                online.add(player);
            }
        }
        OpenMenus.closeFor(host, online);
    }
}
