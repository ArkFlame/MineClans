package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.services.UpgradePlanner.BalanceSource;
import com.arkflame.mineclans.services.UpgradePlanner.RefundRoute;
import com.arkflame.mineclans.services.UpgradePlanner.SlotTake;

public class UpgradePlannerTest {

    @Test
    public void balanceSourceFollowsTheSameOrderAsTheOriginalChain() {
        // A point waives the price, whatever the funds say.
        assertEquals(BalanceSource.POINT, UpgradePlanner.balanceSource(true, false, false, false));
        assertEquals(BalanceSource.POINT, UpgradePlanner.balanceSource(true, false, true, true));
        // Bank funds read the clan balance, even when a wallet object exists.
        assertEquals(BalanceSource.BANK, UpgradePlanner.balanceSource(false, true, false, false));
        // Wallet funds with a wallet read the wallet balance.
        assertEquals(BalanceSource.WALLET, UpgradePlanner.balanceSource(false, false, true, true));
        // Wallet funds without a wallet, or no funds at all, give an unknown balance (the flow then refuses).
        assertEquals(BalanceSource.UNKNOWN, UpgradePlanner.balanceSource(false, false, true, false));
        assertEquals(BalanceSource.UNKNOWN, UpgradePlanner.balanceSource(false, false, false, false));
    }

    @Test
    public void refundRoutingTable() {
        // Clan bank rows with money go to the bank, unless the clan is disbanding: then the wallet.
        assertEquals(RefundRoute.CLAN_BANK, UpgradePlanner.refundRoute(refundFunds("CLAN_BANK"), 10.0, false));
        assertEquals(RefundRoute.WALLET, UpgradePlanner.refundRoute(refundFunds("CLAN_BANK"), 10.0, true));
        // No money: items only, whichever account it came from.
        assertEquals(RefundRoute.ITEMS_ONLY, UpgradePlanner.refundRoute(refundFunds("CLAN_BANK"), 0.0, false));
        assertEquals(RefundRoute.ITEMS_ONLY, UpgradePlanner.refundRoute(refundFunds("WALLET"), 0.0, false));
        assertEquals(RefundRoute.ITEMS_ONLY, UpgradePlanner.refundRoute(refundFunds("CLAN_BANK"), -1.0, true));
        // Wallet refunds with money pay the wallet.
        assertEquals(RefundRoute.WALLET, UpgradePlanner.refundRoute(refundFunds("WALLET"), 10.0, false));
        assertEquals(RefundRoute.WALLET, UpgradePlanner.refundRoute(refundFunds("WALLET"), 10.0, true));
    }

    @Test
    public void itemTakesRemoveOnlyTheOwedAmountAndClearEmptiedSlots() {
        int[] amounts = { 16, 4, 0, 9 };
        int[] owed = { 6, 4, 0, 2 };
        List<SlotTake> takes = UpgradePlanner.itemTakes(amounts, slot -> owed[slot]);
        assertEquals(3, takes.size());
        assertEquals(new SlotTake(0, 6, 10, false), takes.get(0));
        assertEquals(new SlotTake(1, 4, 0, true), takes.get(1));
        assertEquals(new SlotTake(3, 2, 7, false), takes.get(2));
    }

    @Test
    public void itemTakesSkipSlotsThatGiveNothing() {
        List<SlotTake> takes = UpgradePlanner.itemTakes(new int[] { 5, 5 }, slot -> 0);
        assertTrue(takes.isEmpty());
    }

    @Test
    public void itemTakesKeepTheTotalTheAllocationAsked() {
        int[] amounts = { 3, 7, 12 };
        int[] owed = { 3, 2, 12 };
        int total = 0;
        for (SlotTake take : UpgradePlanner.itemTakes(amounts, slot -> owed[slot])) {
            total += take.removed;
            assertEquals(amounts[take.slot], take.removed + take.leftover);
        }
        assertEquals(17, total);
    }

    private static com.arkflame.mineclans.services.UpgradeRefund.Funds refundFunds(String name) {
        return com.arkflame.mineclans.services.UpgradeRefund.Funds.valueOf(name);
    }
}
