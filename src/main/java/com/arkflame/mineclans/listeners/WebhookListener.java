package com.arkflame.mineclans.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.FactionCreateEvent;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.models.Faction;

/** Forwards clan lifecycle events to the optional webhook when enabled. */
public final class WebhookListener implements Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreate(FactionCreateEvent event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return;
        }
        plugin.getWebhookService().clanCreated(event.getFactionName(),
                event.getCreator() == null ? null : event.getCreator().getName());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDisband(FactionDisbandEvent event) {
        MineClans plugin = MineClans.getInstance();
        Faction faction = event.getFaction();
        if (plugin == null || faction == null) {
            return;
        }
        plugin.getWebhookService().clanDisbanded(faction.getName(),
                event.getActor() == null ? null : event.getActor().getName());
    }
}
