package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.arkflame.mineclans.api.events.BankTransactionEvent;
import com.arkflame.mineclans.api.events.ClaimEvent;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.FactionRenameEvent;
import com.arkflame.mineclans.api.events.HomeChangeEvent;
import com.arkflame.mineclans.api.events.RelationChangeEvent;
import com.arkflame.mineclans.api.events.UpgradeEvent;
import com.arkflame.mineclans.models.Faction;

/**
 * Feeds the clan audit log from the API events that the clan operations already fire, so
 * the operations themselves stay free of audit calls.
 *
 * <p>Handlers run at {@link EventPriority#MONITOR}. Cancellable events use
 * {@code ignoreCancelled}, so an action another plugin stopped is not logged as done.
 * Every write goes through {@link AuditLogFeature#record}, which hands it to the database
 * executor; nothing here touches the database on the primary thread.
 */
public final class AuditEventListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClaim(ClaimEvent event) {
        String action = event.getAction() == ClaimEvent.Action.CLAIM ? "claim" : "unclaim";
        record(event.getFaction(), event.getPlayer(), action,
                event.getWorldName() + " " + event.getChunkX() + "," + event.getChunkZ());
    }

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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBankTransaction(BankTransactionEvent event) {
        if (event.getAction() != BankTransactionEvent.Action.WITHDRAW) {
            return;
        }
        if (event.getAmount() < AuditLogFeature.bankWithdrawThreshold()) {
            return;
        }
        record(event.getFaction(), event.getActor(), "bank-withdraw",
                String.format(java.util.Locale.ROOT, "%.2f", event.getAmount()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUpgrade(UpgradeEvent event) {
        record(event.getFaction(), event.getPlayer(), "upgrade",
                event.getUpgradeType() + " " + event.getCurrentLevel() + " -> " + event.getNextLevel());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRename(FactionRenameEvent event) {
        record(event.getFaction(), event.getActor(), "rename", event.getOldName() + " -> " + event.getNewName());
    }

    /** Not ignoring cancelled events: a blocked disband attempt is the thing worth seeing. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisband(FactionDisbandEvent event) {
        record(event.getFaction(), event.getActor(), "disband",
                event.isCancelled() ? "attempt cancelled" : "completed");
    }

    private static void record(Faction faction, Player actor, String action, String detail) {
        String name = actor == null ? "?" : actor.getName();
        AuditLogFeature.record(faction, name, action, detail);
    }
}
