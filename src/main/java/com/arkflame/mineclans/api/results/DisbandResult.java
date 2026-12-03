package com.arkflame.mineclans.api.results;

import com.arkflame.mineclans.models.Faction;

public class DisbandResult {
    private DisbandResultState state;
    private Faction faction;
    private double refund;

    public DisbandResult(DisbandResultState state, Faction faction, double refund) {
        this.state = state;
        this.faction = faction;
        this.refund = refund;
    }

    public DisbandResult(DisbandResultState state, Faction faction) {
        this(state, faction, 0);
    }

    public DisbandResult(DisbandResultState state) {
        this(state, null, 0);
    }

    public DisbandResultState getState() {
        return state;
    }

    public Faction getFaction() {
        return faction;
    }

    /** Clan creation fee owed back to the leader after a successful disband; zero when none. */
    public double getRefund() {
        return refund;
    }

    public enum DisbandResultState {
        SUCCESS,
        NO_PERMISSION,
        NO_FACTION,
        CANCELLED,
    }
}