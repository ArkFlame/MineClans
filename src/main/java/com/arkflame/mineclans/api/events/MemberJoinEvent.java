package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a player joins a clan. Cancelling the event rejects the join.
 */
public class MemberJoinEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Faction faction;
    private boolean cancelled;

    public MemberJoinEvent(Player player, Faction faction) {
        this.player = player;
        this.faction = faction;
    }

    /** @return the joining player, may be null for API calls */
    public Player getPlayer() {
        return player;
    }

    /** @return the clan being joined */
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
