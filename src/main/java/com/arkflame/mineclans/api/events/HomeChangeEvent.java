package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.utils.LocationData;

/**
 * Fired when a clan home is set or deleted. {@link Action#SET} is cancellable and
 * aborts the change; {@link Action#DELETE} is informational and fired after the
 * home was cleared. Immutable apart from the cancellation flag.
 */
public class HomeChangeEvent extends Event implements Cancellable {
    public enum Action {
        SET,
        DELETE
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction faction;
    private final Action action;
    private final LocationData location;
    private boolean cancelled;

    public HomeChangeEvent(Player actor, Faction faction, Action action, LocationData location) {
        this.actor = actor;
        this.faction = faction;
        this.action = action;
        this.location = location;
    }

    /** @return the acting player, may be null for system changes */
    public Player getActor() {
        return actor;
    }

    /** @return the clan whose home changes */
    public Faction getFaction() {
        return faction;
    }

    /** @return whether the home is being set or deleted */
    public Action getAction() {
        return action;
    }

    /** @return the new home location, or the cleared location for deletes */
    public LocationData getLocation() {
        return location;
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
