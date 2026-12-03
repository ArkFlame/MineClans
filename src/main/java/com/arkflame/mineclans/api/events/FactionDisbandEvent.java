package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a clan is disbanded. Cancelling the event aborts the disband.
 */
public class FactionDisbandEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction faction;
    private final boolean admin;
    private boolean cancelled;

    public FactionDisbandEvent(Player actor, Faction faction, boolean admin) {
        this.actor = actor;
        this.faction = faction;
        this.admin = admin;
    }

    /** @return the player requesting the disband, may be null for admin/API calls */
    public Player getActor() {
        return actor;
    }

    /** @return the clan being disbanded */
    public Faction getFaction() {
        return faction;
    }

    /** @return true when the disband was requested by an administrator */
    public boolean isAdmin() {
        return admin;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
