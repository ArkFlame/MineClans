package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.models.Faction;

/** Closes the open menus of every online member when their clan disbands. See {@link OpenMenus}. */
public final class MenuLifecycleListener implements Listener {

    @EventHandler
    public void onDisband(FactionDisbandEvent event) {
        Faction faction = event.getFaction();
        if (faction == null) {
            return;
        }
        List<Player> online = new ArrayList<>();
        for (UUID memberId : faction.getMembers()) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null) {
                online.add(player);
            }
        }
        OpenMenus.closeFor(online);
    }
}
