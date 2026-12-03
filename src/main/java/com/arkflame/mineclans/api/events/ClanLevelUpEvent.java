package com.arkflame.mineclans.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired once for each clan level reached, after the new level has been saved.
 * Informational and immutable. Dispatched on the primary thread.
 */
public class ClanLevelUpEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Faction faction;
    private final int level;
    private final int upgradePoints;
    private final double money;

    public ClanLevelUpEvent(Faction faction, int level, int upgradePoints, double money) {
        this.faction = faction;
        this.level = level;
        this.upgradePoints = upgradePoints;
        this.money = money;
    }

    /** @return the clan that levelled up */
    public Faction getFaction() {
        return faction;
    }

    /** @return the level reached */
    public int getLevel() {
        return level;
    }

    /** @return upgrade points granted by this level */
    public int getUpgradePoints() {
        return upgradePoints;
    }

    /** @return money granted by this level */
    public double getMoney() {
        return money;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
