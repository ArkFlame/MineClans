package com.arkflame.mineclans.listeners;

import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

public class PlayerQuitListener implements Listener {
    private FactionPlayerManager factionPlayerManager;

    public PlayerQuitListener(FactionPlayerManager factionPlayerManager) {
        this.factionPlayerManager = factionPlayerManager;
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        MineClans plugin = MineClans.getInstance();
        if (plugin.getBorders() != null) {
            plugin.getBorders().quit(player);
        }
        if (plugin.getGlow() != null) {
            plugin.getGlow().quit(player);
        }
        plugin.getTeleportScheduler().cancelTeleport(player);
        if (plugin.getHolograms() != null) {
            plugin.getHolograms().hide(player);
        }
        plugin.getLanguages().forget(player);
        com.arkflame.mineclans.managers.ChatSpyManager.getInstance().forget(id);
        FactionPlayer factionPlayer = factionPlayerManager.getIfCached(id);
        Faction faction = factionPlayer != null ? factionPlayer.getFaction() : null;
        if (faction != null) {
            Location rallyPoint = faction.getRallyPoint();
            if (rallyPoint != null) {
                plugin.getProtocolLibHook().removeFakeBeacon(player);
            }
            faction.removeEffects(player);
        }
        factionPlayerManager.saveOnQuit(id).whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Failed to save departing player " + id, error);
            }
        });
    }
}
