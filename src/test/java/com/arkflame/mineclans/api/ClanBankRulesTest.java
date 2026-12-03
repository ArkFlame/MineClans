package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.enums.Rank;

/** Characterizes the pure clan bank gates behind {@link ClanBankOps}. No server or Vault needed. */
public class ClanBankRulesTest {

    @Test
    public void nonFiniteOrNonPositiveAmountsAreInvalid() {
        double[] bad = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -0.0, -1.0,
            -Double.MIN_VALUE};
        for (double amount : bad) {
            assertEquals(WithdrawResultType.INVALID_AMOUNT,
                    ClanBankRules.checkWithdraw(amount, true, true, false, Rank.LEADER));
            assertEquals(DepositResultType.INVALID_AMOUNT,
                    ClanBankRules.checkDeposit(amount, true, true, false, Rank.LEADER));
        }
    }

    @Test
    public void smallestPositiveAmountIsValid() {
        assertTrue(ClanBankRules.isValidAmount(Double.MIN_VALUE));
        assertTrue(ClanBankRules.isValidAmount(Double.MAX_VALUE));
    }

    @Test
    public void invalidAmountWinsOverEveryOtherGate() {
        assertEquals(WithdrawResultType.INVALID_AMOUNT,
                ClanBankRules.checkWithdraw(Double.NaN, false, false, true, Rank.RECRUIT));
        assertEquals(DepositResultType.INVALID_AMOUNT,
                ClanBankRules.checkDeposit(-5, false, false, true, Rank.RECRUIT));
    }

    @Test
    public void gatesApplyInDocumentedOrder() {
        assertEquals(WithdrawResultType.NO_ECONOMY,
                ClanBankRules.checkWithdraw(10, false, false, true, Rank.LEADER));
        assertEquals(WithdrawResultType.NOT_IN_FACTION,
                ClanBankRules.checkWithdraw(10, true, false, true, Rank.LEADER));
        assertEquals(WithdrawResultType.CLAN_GONE,
                ClanBankRules.checkWithdraw(10, true, true, true, Rank.RECRUIT));
        assertEquals(WithdrawResultType.NO_PERMISSION,
                ClanBankRules.checkWithdraw(10, true, true, false, Rank.RECRUIT));

        assertEquals(DepositResultType.NO_ECONOMY,
                ClanBankRules.checkDeposit(10, false, false, true, Rank.LEADER));
        assertEquals(DepositResultType.NOT_IN_FACTION,
                ClanBankRules.checkDeposit(10, true, false, true, Rank.LEADER));
        assertEquals(DepositResultType.CLAN_GONE,
                ClanBankRules.checkDeposit(10, true, true, true, Rank.RECRUIT));
    }

    @Test
    public void withdrawRequiresCoLeaderOrAbove() {
        assertEquals(WithdrawResultType.NO_PERMISSION,
                ClanBankRules.checkWithdraw(10, true, true, false, Rank.MODERATOR));
        assertNull(ClanBankRules.checkWithdraw(10, true, true, false, Rank.COLEADER));
        assertNull(ClanBankRules.checkWithdraw(10, true, true, false, Rank.LEADER));
    }

    @Test
    public void depositAllowsEveryMemberRank() {
        for (Rank rank : Rank.values()) {
            assertNull("rank " + rank, ClanBankRules.checkDeposit(10, true, true, false, rank));
        }
    }

    @Test
    public void withdrawFundsCheckAllowsExactBalance() {
        assertTrue(ClanBankRules.hasFundsFor(100.0, 100.0));
        assertFalse(ClanBankRules.hasFundsFor(99.99, 100.0));
        assertFalse(ClanBankRules.hasFundsFor(0.0, 0.01));
    }
}
