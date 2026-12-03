package com.arkflame.mineclans.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired when a clan completes a quest for the current period, before its
 * rewards are granted. Informational and immutable. Dispatched on the primary thread.
 */
public class QuestCompleteEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Faction faction;
    private final String questId;

    public QuestCompleteEvent(Faction faction, String questId) {
        this.faction = faction;
        this.questId = questId;
    }

    /** @return the clan that completed the quest */
    public Faction getFaction() {
        return faction;
    }

    /** @return the configured quest identifier */
    public String getQuestId() {
        return questId;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
