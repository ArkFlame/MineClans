package com.arkflame.mineclans.api.results;

import com.arkflame.mineclans.models.Faction;

public class RenameResult {
    private Faction faction;
    private RenameResultState state;

    public RenameResult(Faction faction, RenameResultState state) {
        this.faction = faction;
        this.state = state;
    }

    public Faction getFaction() {
        return faction;
    }

    public RenameResultState getState() {
        return state;
    }

    public enum RenameResultState {
        SUCCESS,
        NOT_IN_FACTION,
        ALREADY_EXISTS, 
        NULL_NAME, 
        ERROR, 
        NO_PERMISSION,
        COOLDOWN,
        INVALID_NAME,
        /** A listener cancelled the {@link com.arkflame.mineclans.api.events.FactionRenameEvent}. */
        CANCELLED,
        /** rename.yml sets a cost and there is no Vault economy to take it from. */
        NO_ECONOMY,
        /** rename.yml sets a cost and the renamer cannot pay it. */
        INSUFFICIENT_FUNDS
    }
}
