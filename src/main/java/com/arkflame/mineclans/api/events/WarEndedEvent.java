package com.arkflame.mineclans.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import com.arkflame.mineclans.models.Faction;

/**
 * Fired on the server thread after a war ends and its result is settled: kill limit, duration
 * timer or a mutual end through {@code /f war end}. Informational and immutable. The reward is
 * already paid from the loser bank to the winner bank when this event fires.
 */
public class WarEndedEvent extends Event {
    /** Why the war ended. */
    public enum Reason {
        /** Both clans agreed through {@code /f war end}. No winner, no reward. */
        MUTUAL,
        /** One clan reached the win-kills limit. */
        KILLS,
        /** The war-duration timer ran out. The clan with more kills wins; a tie is a draw. */
        DURATION
    }

    private static final HandlerList HANDLERS = new HandlerList();

    private final Faction attacker;
    private final Faction defender;
    private final Faction winner;
    private final Faction loser;
    private final Reason reason;
    private final long attackerKills;
    private final long defenderKills;
    private final double reward;

    public WarEndedEvent(Faction attacker, Faction defender, Faction winner, Faction loser, Reason reason,
            long attackerKills, long defenderKills, double reward) {
        this.attacker = attacker;
        this.defender = defender;
        this.winner = winner;
        this.loser = loser;
        this.reason = reason;
        this.attackerKills = attackerKills;
        this.defenderKills = defenderKills;
        this.reward = reward;
    }

    /** @return the clan that declared the war (the first side passed to the war service) */
    public Faction getAttacker() {
        return attacker;
    }

    /** @return the clan the war was declared on */
    public Faction getDefender() {
        return defender;
    }

    /** @return the winning clan, or null for a mutual end or a draw */
    public Faction getWinner() {
        return winner;
    }

    /** @return the losing clan, or null for a mutual end or a draw */
    public Faction getLoser() {
        return loser;
    }

    /** @return why the war ended */
    public Reason getReason() {
        return reason;
    }

    /** @return kills the attacker scored on the defender during the war */
    public long getAttackerKills() {
        return attackerKills;
    }

    /** @return kills the defender scored on the attacker during the war */
    public long getDefenderKills() {
        return defenderKills;
    }

    /** @return the money moved from the loser bank to the winner bank, 0 when none moved */
    public double getReward() {
        return reward;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
