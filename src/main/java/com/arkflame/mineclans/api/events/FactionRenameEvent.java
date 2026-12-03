package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a clan is renamed. Cancelling the event leaves the name unchanged.
 * Immutable apart from the cancellation flag.
 */
public class FactionRenameEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction faction;
    private final String oldName;
    private final String newName;
    private boolean cancelled;

    public FactionRenameEvent(Player actor, Faction faction, String oldName, String newName) {
        this.actor = actor;
        this.faction = faction;
        this.oldName = oldName;
        this.newName = newName;
    }

    /** @return the player renaming the clan */
    public Player getActor() {
        return actor;
    }

    /** @return the clan being renamed */
    public Faction getFaction() {
        return faction;
    }

    /** @return the name before the rename */
    public String getOldName() {
        return oldName;
    }

    /** @return the requested new name */
    public String getNewName() {
        return newName;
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
