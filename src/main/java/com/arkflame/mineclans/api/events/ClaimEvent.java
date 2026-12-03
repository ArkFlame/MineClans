package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a clan claims a chunk. Cancelling the event aborts the claim.
 */
public class ClaimEvent extends Event implements Cancellable {
    public enum Action {
        CLAIM,
        UNCLAIM
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Faction faction;
    private final int chunkX;
    private final int chunkZ;
    private final String worldName;
    private final Action action;
    private boolean cancelled;

    public ClaimEvent(Player player, Faction faction, int chunkX, int chunkZ, String worldName, Action action) {
        this.player = player;
        this.faction = faction;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.worldName = worldName;
        this.action = action;
    }

    /** @return the acting player, may be null for administrative unclaims */
    public Player getPlayer() {
        return player;
    }

    /** @return the clan claiming or unclaiming the chunk */
    public Faction getFaction() {
        return faction;
    }

    /** @return the chunk X coordinate */
    public int getChunkX() {
        return chunkX;
    }

    /** @return the chunk Z coordinate */
    public int getChunkZ() {
        return chunkZ;
    }

    /** @return the world name holding the chunk */
    public String getWorldName() {
        return worldName;
    }

    /** @return whether this is a claim or an unclaim */
    public Action getAction() {
        return action;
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
