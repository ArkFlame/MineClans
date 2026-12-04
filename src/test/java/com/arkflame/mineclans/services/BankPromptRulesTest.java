package com.arkflame.mineclans.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.menus.EnteringType;

/**
 * A rank change clears a pending bank prompt only when the prompt needs a permission the member no longer has:
 * a withdraw prompt after a demotion below the withdraw rank. A deposit prompt needs no withdraw permission.
 */
public class BankPromptRulesTest {

    @Test
    public void aDemotionBelowWithdrawClearsAPendingWithdrawPrompt() {
        assertTrue(BankPromptRules.mustCancelAfterRankChange(EnteringType.WITHDRAWAL, false));
    }

    @Test
    public void aWithdrawPromptSurvivesARankChangeThatKeepsWithdraw() {
        assertFalse(BankPromptRules.mustCancelAfterRankChange(EnteringType.WITHDRAWAL, true));
    }

    @Test
    public void aDepositPromptIsNotTiedToTheWithdrawPermission() {
        assertFalse(BankPromptRules.mustCancelAfterRankChange(EnteringType.DEPOSIT, false));
    }

    @Test
    public void noPendingPromptHasNothingToCancel() {
        assertFalse(BankPromptRules.mustCancelAfterRankChange(null, false));
    }
}
