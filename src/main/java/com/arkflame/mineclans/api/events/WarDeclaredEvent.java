package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired after a clan declares war (sets an ENEMY relation) on another clan.
 * Informational and immutable; veto a war through {@link RelationChangeEvent}.
 */
public class WarDeclaredEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction attacker;
    private final Faction defender;

    public WarDeclaredEvent(Player actor, Faction attacker, Faction defender) {
        this.actor = actor;
        this.attacker = attacker;
        this.defender = defender;
    }

    /** @return the player declaring war, may be null for API calls */
    public Player getActor() {
        return actor;
    }

    /** @return the clan declaring war */
    public Faction getAttacker() {
        return attacker;
    }

    /** @return the clan war is declared on */
    public Faction getDefender() {
        return defender;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
