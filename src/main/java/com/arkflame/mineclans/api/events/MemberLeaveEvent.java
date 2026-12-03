package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired after a player leaves a clan, either voluntarily or by being kicked.
 * This event is informational and cannot be cancelled.
 */
public class MemberLeaveEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Faction faction;
    private final boolean kicked;

    public MemberLeaveEvent(Player player, Faction faction, boolean kicked) {
        this.player = player;
        this.faction = faction;
        this.kicked = kicked;
    }

    /** @return the leaving player, may be null for API calls */
    public Player getPlayer() {
        return player;
    }

    /** @return the clan being left */
    public Faction getFaction() {
        return faction;
    }

    /** @return true when the player was kicked rather than leaving voluntarily */
    public boolean isKicked() {
        return kicked;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
