package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.services.CreationFeeLedger.Settlement;
import com.arkflame.mineclans.services.CreationFeeService.Charge;

/** Creation-fee rules against in-memory fakes: a balance map for the economy and a feature map for the clan store. */
public class CreationFeeLedgerTest {

    /** Balances by player; records every withdraw and deposit so tests can count them. */
    private static final class FakeEconomy implements CreationFeeLedger.Economy {
        final Map<UUID, Double> balances = new HashMap<>();
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean has(UUID player, double amount) {
            return balance(player) >= amount;
        }

        @Override
        public boolean withdraw(UUID player, double amount) {
            calls.add("withdraw:" + amount);
            if (balance(player) < amount) {
                return false;
            }
            balances.put(player, balance(player) - amount);
            return true;
        }

        @Override
        public boolean deposit(UUID player, double amount) {
            calls.add("deposit:" + amount);
            balances.put(player, balance(player) + amount);
            return true;
        }

        double balance(UUID player) {
            Double value = balances.get(player);
            return value == null ? 0 : value;
        }
    }

    /** Feature values keyed by clan and key, the same shape as the feature table. */
    private static final class FakeStore implements CreationFeeLedger.Store {
        final Map<String, String> values = new HashMap<>();

        @Override
        public String read(UUID clan, String key) {
            return values.get(clan + "/" + key);
        }

        @Override
        public void write(UUID clan, String key, String value) {
            if (value == null) {
                values.remove(clan + "/" + key);
            } else {
                values.put(clan + "/" + key, value);
            }
        }
    }

    private final UUID creator = UUID.randomUUID();
    private final UUID clan = UUID.randomUUID();
    private final FakeEconomy economy = new FakeEconomy();
    private final FakeStore store = new FakeStore();

    private CreationFeeLedger ledger() {
        return new CreationFeeLedger(economy, store);
    }

    private void fund(double amount) {
        economy.balances.put(creator, amount);
    }

    @Test
    public void feeIsChargedExactlyOnceForOneCreation() {
        fund(1500);

        Charge charge = ledger().charge(creator, true, 1000);

        assertEquals(Charge.PAID, charge);
        assertEquals("one withdraw per creation", 1, economy.calls.stream().filter(c -> c.startsWith("withdraw")).count());
        assertEquals(500.0, economy.balance(creator), 0.0);
    }

    @Test
    public void noChargeWhenTheSwitchIsOff() {
        fund(1500);

        assertEquals(Charge.FREE, ledger().charge(creator, false, 1000));
        assertTrue(economy.calls.isEmpty());
        assertEquals(1500.0, economy.balance(creator), 0.0);
    }

    @Test
    public void noChargeWhenTheCostIsZeroOrNegative() {
        fund(1500);

        assertEquals(Charge.FREE, ledger().charge(creator, true, 0));
        assertEquals(Charge.FREE, ledger().charge(creator, true, -5));
        assertTrue(economy.calls.isEmpty());
    }

    @Test
    public void insufficientFundsBlocksCreationWithoutWithdrawing() {
        fund(999);

        assertEquals(Charge.INSUFFICIENT, ledger().charge(creator, true, 1000));
        assertTrue("nothing may be withdrawn when the creator cannot pay", economy.calls.isEmpty());
        assertEquals(999.0, economy.balance(creator), 0.0);
    }

    @Test
    public void missingEconomyBlocksCreationWhenTheFeeIsOn() {
        assertEquals(Charge.NO_ECONOMY, new CreationFeeLedger(null, store).charge(creator, true, 1000));
    }

    @Test
    public void clanThatSavedKeepsTheFee() {
        Settlement settlement = ledger().settle(creator, true, Charge.PAID, 1000);

        assertEquals(Settlement.KEPT, settlement);
        assertTrue("a saved clan must not be refunded at creation", economy.calls.isEmpty());
    }

    @Test
    public void failedSaveReturnsTheFeeExactlyOnce() {
        fund(0);

        Settlement settlement = ledger().settle(creator, false, Charge.PAID, 1000);

        assertEquals(Settlement.RETURNED, settlement);
        assertEquals("deposit:1000.0", economy.calls.get(0));
        assertEquals(1, economy.calls.size());
        assertEquals(1000.0, economy.balance(creator), 0.0);
    }

    @Test
    public void nothingIsReturnedWhenNothingWasCharged() {
        assertEquals(Settlement.NOT_CHARGED, ledger().settle(creator, false, Charge.FREE, 1000));
        assertEquals(Settlement.NOT_CHARGED, ledger().settle(creator, false, Charge.INSUFFICIENT, 1000));
        assertTrue(economy.calls.isEmpty());
    }

    @Test
    public void aFailedPaybackIsReportedNotSwallowed() {
        CreationFeeLedger noEconomy = new CreationFeeLedger(null, store);

        assertEquals(Settlement.RETURN_FAILED, noEconomy.settle(creator, false, Charge.PAID, 1000));
    }

    @Test
    public void refundIsOmittedWhenRefundsAreOff() {
        ledger().recordPaid(clan, 1000);

        assertEquals(0.0, ledger().claimRefund(clan, false), 0.0);
        assertEquals("the record is kept when refunds are off", "1000.0", store.read(clan, CreationFeeLedger.KEY_PAID));
    }

    @Test
    public void disbandRefundsTheRecordedFeeWhenRefundsAreOn() {
        ledger().recordPaid(clan, 1000);

        assertEquals(1000.0, ledger().claimRefund(clan, true), 0.0);
    }

    @Test
    public void clanWithoutARecordPaysNothing() {
        assertEquals(0.0, ledger().claimRefund(clan, true), 0.0);
    }

    @Test
    public void refundIsPaidOnlyOnceEvenIfDisbandRunsAgain() {
        ledger().recordPaid(clan, 1000);

        double first = ledger().claimRefund(clan, true);
        double second = ledger().claimRefund(clan, true);

        assertEquals(1000.0, first, 0.0);
        assertEquals("a second disband must not refund again", 0.0, second, 0.0);
        assertEquals("the refunded marker is written when the amount is claimed", "1",
                store.read(clan, CreationFeeLedger.KEY_REFUNDED));
    }

    @Test
    public void refundGoesToTheOwnerNotTheLeaderWhoDisbands() {
        UUID owner = UUID.randomUUID();
        UUID leader = UUID.randomUUID();

        assertEquals(owner, CreationFeeLedger.refundRecipient(owner, leader));
        assertEquals("with no recorded owner the disbanding leader is paid", leader,
                CreationFeeLedger.refundRecipient(null, leader));
    }
}
