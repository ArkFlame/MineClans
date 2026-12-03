package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;

/**
 * Fired before the relation from one clan to another changes. Cancelling the
 * event keeps the previous relation. Immutable apart from the cancellation flag.
 */
public class RelationChangeEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction faction;
    private final Faction otherFaction;
    private final RelationType previousType;
    private final RelationType newType;
    private boolean cancelled;

    public RelationChangeEvent(Player actor, Faction faction, Faction otherFaction,
            RelationType previousType, RelationType newType) {
        this.actor = actor;
        this.faction = faction;
        this.otherFaction = otherFaction;
        this.previousType = previousType;
        this.newType = newType;
    }

    /** @return the player changing the relation, may be null for API calls */
    public Player getActor() {
        return actor;
    }

    /** @return the clan whose relation is changing */
    public Faction getFaction() {
        return faction;
    }

    /** @return the clan the relation points at */
    public Faction getOtherFaction() {
        return otherFaction;
    }

    /** @return the previous relation, or null when none was recorded */
    public RelationType getPreviousType() {
        return previousType;
    }

    /** @return the relation that will be applied */
    public RelationType getNewType() {
        return newType;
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
