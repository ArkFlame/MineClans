package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a clan is created. Cancelling the event aborts creation.
 */
public class FactionCreateEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player creator;
    private final String factionName;
    private final Faction faction;
    private boolean cancelled;

    public FactionCreateEvent(Player creator, String factionName, Faction faction) {
        this.creator = creator;
        this.factionName = factionName;
        this.faction = faction;
    }

    /** @return the player creating the clan, may be null for API calls */
    public Player getCreator() {
        return creator;
    }

    /** @return the requested clan name */
    public String getFactionName() {
        return factionName;
    }

    /** @return the newly created clan, may be null before creation */
    public Faction getFaction() {
        return faction;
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
