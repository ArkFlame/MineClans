package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.UpgradeType;

/**
 * Fired before a clan upgrade is purchased. Cancelling the event aborts the
 * purchase and leaves the clan balance untouched.
 */
public class UpgradeEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Faction faction;
    private final UpgradeType type;
    private final int currentLevel;
    private final int nextLevel;
    private boolean cancelled;

    public UpgradeEvent(Player player, Faction faction, UpgradeType type, int currentLevel, int nextLevel) {
        this.player = player;
        this.faction = faction;
        this.type = type;
        this.currentLevel = currentLevel;
        this.nextLevel = nextLevel;
    }

    /** @return the purchasing player */
    public Player getPlayer() {
        return player;
    }

    /** @return the clan being upgraded */
    public Faction getFaction() {
        return faction;
    }

    /** @return the upgrade being purchased */
    public UpgradeType getUpgradeType() {
        return type;
    }

    /** @return the level before the purchase */
    public int getCurrentLevel() {
        return currentLevel;
    }

    /** @return the level after a successful purchase */
    public int getNextLevel() {
        return nextLevel;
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
