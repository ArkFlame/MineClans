package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.arkflame.mineclans.services.BankClickPolicy.Verdict;

/** The personal bank click checks as a table: no clan, stale withdraw role, in-flight gate, and the happy path. */
public class BankClickPolicyTest {

    @Test
    public void everyCombinationFollowsTheOrderNoClanThenRoleThenGate() {
        boolean[] bools = {false, true};
        for (boolean inClan : bools) {
            for (boolean withdrawal : bools) {
                for (boolean mayWithdraw : bools) {
                    for (boolean inFlight : bools) {
                        Verdict expected;
                        if (!inClan) {
                            expected = Verdict.NO_FACTION;
                        } else if (withdrawal && !mayWithdraw) {
                            expected = Verdict.NO_PERMISSION;
                        } else if (inFlight) {
                            expected = Verdict.IN_FLIGHT;
                        } else {
                            expected = Verdict.PROCEED;
                        }
                        assertEquals("clan=" + inClan + " withdraw=" + withdrawal + " role=" + mayWithdraw
                                + " inFlight=" + inFlight, expected,
                                BankClickPolicy.check(inClan, withdrawal, mayWithdraw, inFlight));
                    }
                }
            }
        }
    }

    @Test
    public void revokedWithdrawRoleIsRefusedOnTheNextClick() {
        // The menu was opened with the role; the role is removed afterwards. The next withdraw click must be refused.
        assertEquals(Verdict.PROCEED, BankClickPolicy.check(true, true, true, false));
        assertEquals(Verdict.NO_PERMISSION, BankClickPolicy.check(true, true, false, false));
    }

    @Test
    public void aDepositIsNotBlockedByTheWithdrawRole() {
        assertEquals(Verdict.PROCEED, BankClickPolicy.check(true, false, false, false));
    }

    @Test
    public void aSecondClickWhileAMoveRunsIsRefusedForBothDirections() {
        assertEquals(Verdict.IN_FLIGHT, BankClickPolicy.check(true, false, false, true));
        assertEquals(Verdict.IN_FLIGHT, BankClickPolicy.check(true, true, true, true));
    }

    @Test
    public void aPlayerWithoutAClanIsRefusedFirstWhateverElseIsTrue() {
        assertEquals(Verdict.NO_FACTION, BankClickPolicy.check(false, true, true, true));
    }
}
