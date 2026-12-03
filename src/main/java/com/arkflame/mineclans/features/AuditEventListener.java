package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.HomeChangeEvent;
import com.arkflame.mineclans.api.events.RelationChangeEvent;
import com.arkflame.mineclans.models.Faction;

/**
 * Feeds the clan audit log from API events that cannot fail after they fire. Handlers run
 * at {@link EventPriority#MONITOR} and ignore cancelled events, so an action another plugin
 * stopped is not logged as done.
 *
 * <p>Events that fire before a step which can still fail are not handled here. Claims,
 * bank withdrawals, upgrades, renames and completed disbands are recorded by the code that
 * runs when the action succeeds, through {@link AuditLogFeature}. Recording them from the
 * pre-action event would log actions that were refused or rolled back.
 *
 * <p>Every write goes through {@link AuditLogFeature#record}, which hands it to the database
 * executor; nothing here touches the database on the primary thread.
 */
public final class AuditEventListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHomeChange(HomeChangeEvent event) {
        String action = event.getAction() == HomeChangeEvent.Action.SET ? "home-set" : "home-delete";
        record(event.getFaction(), event.getActor(), action, "");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRelation(RelationChangeEvent event) {
        String other = event.getOtherFaction() == null ? "?" : event.getOtherFaction().getName();
        record(event.getFaction(), event.getActor(), "relation", event.getNewType() + " with " + other);
    }

    /**
     * Logs only a blocked attempt, which the clan survives and should see. A completed disband
     * deletes the clan, so it is recorded in the disband ledger after the delete commits.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisband(FactionDisbandEvent event) {
        if (event.isCancelled()) {
            record(event.getFaction(), event.getActor(), "disband", "attempt cancelled");
        }
    }

    private static void record(Faction faction, Player actor, String action, String detail) {
        String name = actor == null ? "?" : actor.getName();
        AuditLogFeature.record(faction, name, action, detail);
    }
}
