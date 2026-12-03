package com.arkflame.mineclans.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired before a clan bank deposit or withdrawal moves money. Cancelling the
 * event aborts the transaction before any economy change. Immutable apart from
 * the cancellation flag.
 */
public class BankTransactionEvent extends Event implements Cancellable {
    public enum Action {
        DEPOSIT,
        WITHDRAW
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player actor;
    private final Faction faction;
    private final Action action;
    private final double amount;
    private boolean cancelled;

    public BankTransactionEvent(Player actor, Faction faction, Action action, double amount) {
        this.actor = actor;
        this.faction = faction;
        this.action = action;
        this.amount = amount;
    }

    /** @return the player moving money */
    public Player getActor() {
        return actor;
    }

    /** @return the clan bank involved */
    public Faction getFaction() {
        return faction;
    }

    /** @return deposit or withdraw */
    public Action getAction() {
        return action;
    }

    /** @return the requested amount */
    public double getAmount() {
        return amount;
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
