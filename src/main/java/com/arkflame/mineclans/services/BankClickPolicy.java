package com.arkflame.mineclans.services;

/**
 * The checks a personal bank menu click runs before it may move money, as one pure decision. The menu feeds in live
 * facts read at click time (clan membership, the withdraw role, the in-flight gate), so a rank revoked after the menu
 * was opened is refused on the next click, and a second click during a running move is refused. No Bukkit, no plugin.
 */
public final class BankClickPolicy {

    /** What a click may do. Anything but {@link #PROCEED} sends nothing or one refusal and moves no money. */
    public enum Verdict {
        /** The player is not in a clan: the no-faction line. */
        NO_FACTION,
        /** A withdrawal without the withdraw role: the no-permission line. */
        NO_PERMISSION,
        /** Another deposit or withdraw is still running for this player: silently ignored. */
        IN_FLIGHT,
        /** Every check passed: the move may start. */
        PROCEED
    }

    private BankClickPolicy() {
    }

    /**
     * @param inClan     the player currently has a clan
     * @param withdrawal true for a withdraw click, false for a deposit click
     * @param mayWithdraw the player's withdraw role right now (not the value when the menu was opened)
     * @param inFlight   a deposit or withdraw is already running for this player
     */
    public static Verdict check(boolean inClan, boolean withdrawal, boolean mayWithdraw, boolean inFlight) {
        if (!inClan) {
            return Verdict.NO_FACTION;
        }
        if (withdrawal && !mayWithdraw) {
            return Verdict.NO_PERMISSION;
        }
        if (inFlight) {
            return Verdict.IN_FLIGHT;
        }
        return Verdict.PROCEED;
    }
}
