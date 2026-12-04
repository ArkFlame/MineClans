package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.arkflame.mineclans.api.ClanBankOps.PayOutcome;
import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.scheduler.EconomyThread;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.entity.Player;
import org.junit.Test;

/**
 * The classification matrix for money calls. A clean refusal (Vault answers false or FAILURE, or the call never
 * reached Vault) is rolled back. A call that threw after it may have reached Vault is UNCERTAIN: the debit is kept
 * and staff are told. See {@link BankEconomy} and {@code EconomyThread} for which paths throw and which return.
 */
public class ClanBankEconomyMatrixTest {

    /** Scripted BankEconomy: each call answers with the given behaviour and counts how often it ran. */
    private static final class Scripted implements BankEconomy {
        final Behaviour has;
        final Behaviour withdraw;
        final Behaviour deposit;

        Scripted(Behaviour has, Behaviour withdraw, Behaviour deposit) {
            this.has = has;
            this.withdraw = withdraw;
            this.deposit = deposit;
        }

        @Override
        public boolean has(Player player, double amount) {
            return has.answer();
        }

        @Override
        public boolean withdraw(Player player, double amount) {
            return withdraw.answer();
        }

        @Override
        public boolean deposit(Player player, double amount) {
            return deposit.answer();
        }
    }

    interface Behaviour {
        boolean answer();
    }

    private static final Behaviour YES = () -> true;
    private static final Behaviour NO = () -> false;
    private static final Behaviour THROWS = () -> {
        throw new IllegalStateException("vault exploded after the call");
    };
    private static final Behaviour NOT_STARTED = () -> {
        throw new BankEconomy.NotStarted(new RejectedExecutionException("no scheduler"));
    };

    private static final class Capture extends Handler {
        final List<LogRecord> records = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        boolean hasAt(Level level, String text) {
            for (LogRecord record : records) {
                if (record.getLevel() == level && record.getMessage() != null && record.getMessage().contains(text)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static Capture capture(String name) {
        Logger logger = Logger.getLogger(name);
        Capture capture = new Capture();
        logger.setUseParentHandlers(false);
        logger.addHandler(capture);
        return capture;
    }

    private static Player player(String name) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getName")) {
                        return name;
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
    }

    // ---- Matrix rows for the Vault call that pays the player (withdrawal) or charges the player (deposit).

    @Test
    public void paymentReportedAsPaidKeepsTheDebitAndSucceeds() {
        Capture log = capture("matrix-pay-ok");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, YES, YES), () -> Logger.getLogger("matrix-pay-ok"));

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.PAID, outcome);
        assertFalse(ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.SUCCESS, ClanBankOps.resultAfterPayment(outcome));
        assertTrue(log.records.isEmpty());
    }

    @Test
    public void cleanFalseAnswerIsRefusedAndRolledBack() {
        Capture log = capture("matrix-pay-false");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, NO, NO), () -> Logger.getLogger("matrix-pay-false"));

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.REFUSED, outcome);
        assertTrue(ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.ERROR, ClanBankOps.resultAfterPayment(outcome));
        assertTrue(log.records.isEmpty());
    }

    @Test
    public void callThatNeverStartedIsARefusalAndRolledBackNotUncertain() {
        Capture log = capture("matrix-pay-not-started");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, NOT_STARTED, NOT_STARTED),
                () -> Logger.getLogger("matrix-pay-not-started"));

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.REFUSED, outcome);
        assertTrue(ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.ERROR, ClanBankOps.resultAfterPayment(outcome));
        assertFalse("a call that never ran is not uncertain", log.hasAt(Level.SEVERE, "Alex"));
    }

    @Test
    public void throwAfterTheCallMayHaveRunIsUncertainKeepsDebitAndLogsSevere() {
        Capture log = capture("matrix-pay-threw");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, THROWS, THROWS),
                () -> Logger.getLogger("matrix-pay-threw"));

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.UNKNOWN, outcome);
        assertFalse(ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.UNCERTAIN, ClanBankOps.resultAfterPayment(outcome));
        assertTrue(log.hasAt(Level.SEVERE, "Alex"));
    }

    // ---- The same rows for a deposit, where the player's charge is the Vault call.

    @Test
    public void chargeAcceptedIsPaid() {
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, YES, YES), () -> Logger.getLogger("matrix-charge-ok"));

        PayOutcome outcome = ops.chargeDeposit(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.PAID, outcome);
        assertNull(ClanBankOps.depositResultAfterCharge(outcome));
    }

    @Test
    public void chargeRefusedByFalseAnswerIsCleanError() {
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, NO, NO), () -> Logger.getLogger("matrix-charge-false"));

        PayOutcome outcome = ops.chargeDeposit(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.REFUSED, outcome);
        assertEquals(DepositResultType.ERROR, ClanBankOps.depositResultAfterCharge(outcome));
    }

    @Test
    public void chargeThatNeverStartedIsCleanError() {
        Capture log = capture("matrix-charge-not-started");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, NOT_STARTED, NO),
                () -> Logger.getLogger("matrix-charge-not-started"));

        PayOutcome outcome = ops.chargeDeposit(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.REFUSED, outcome);
        assertEquals(DepositResultType.ERROR, ClanBankOps.depositResultAfterCharge(outcome));
        assertFalse(log.hasAt(Level.SEVERE, "Alex"));
    }

    @Test
    public void chargeThatThrewIsUncertainAndLoggedWithThePlayer() {
        Capture log = capture("matrix-charge-threw");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, THROWS, NO), () -> Logger.getLogger("matrix-charge-threw"));

        PayOutcome outcome = ops.chargeDeposit(player("Alex"), 25.0, "Rangers");

        assertEquals(PayOutcome.UNKNOWN, outcome);
        assertEquals(DepositResultType.UNCERTAIN, ClanBankOps.depositResultAfterCharge(outcome));
        assertTrue(log.hasAt(Level.SEVERE, "Alex"));
    }

    // ---- Affordability is read-only: a throw there moves no money, so it is a clean error, not uncertain.

    @Test
    public void affordabilityThrowIsACleanNoAndLogsWarning() {
        Capture log = capture("matrix-has-threw");
        ClanBankOps ops = new ClanBankOps(null, new Scripted(THROWS, NO, NO), () -> Logger.getLogger("matrix-has-threw"));

        assertFalse(ops.canAfford(player("Alex"), 25.0));
        assertTrue(log.hasAt(Level.WARNING, "balance check"));
    }

    @Test
    public void affordabilityAnswerIsPassedThrough() {
        ClanBankOps ops = new ClanBankOps(null, new Scripted(YES, NO, NO), () -> Logger.getLogger("matrix-has-ok"));
        assertTrue(ops.canAfford(player("Alex"), 25.0));
    }

    // ---- Vault adapter: which EconomyThread outcomes throw and which return.

    private static Economy vault(Behaviour withdrawResponse, AtomicInteger calls) {
        return (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[] {Economy.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("withdrawPlayer")) {
                        calls.incrementAndGet();
                        if (withdrawResponse.answer()) {
                            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.SUCCESS, null);
                        }
                        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE, "no funds");
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
    }

    @Test
    public void vaultSuccessResponseReturnsTrue() {
        AtomicInteger calls = new AtomicInteger();
        BankEconomy bank = new VaultBankEconomy(() -> vault(YES, calls), new EconomyThread(() -> true, Runnable::run));

        assertTrue(bank.withdraw(player("Alex"), 10));
        assertEquals(1, calls.get());
    }

    @Test
    public void vaultFailureResponseReturnsFalseWithoutThrowing() {
        AtomicInteger calls = new AtomicInteger();
        BankEconomy bank = new VaultBankEconomy(() -> vault(NO, calls), new EconomyThread(() -> true, Runnable::run));

        assertFalse(bank.withdraw(player("Alex"), 10));
        assertEquals(1, calls.get());
    }

    @Test
    public void refusedHopNeverReachesVaultAndThrowsNotStarted() {
        AtomicInteger calls = new AtomicInteger();
        EconomyThread refusing = new EconomyThread(() -> false, task -> {
            throw new RejectedExecutionException("no scheduler to run the economy call on");
        });
        BankEconomy bank = new VaultBankEconomy(() -> vault(YES, calls), refusing);

        try {
            bank.withdraw(player("Alex"), 10);
            fail("a refused hop must not look like a successful payment");
        } catch (BankEconomy.NotStarted expected) {
            assertTrue(expected.getCause() instanceof RejectedExecutionException);
        }
        assertEquals(0, calls.get());
    }

    @Test
    public void vaultThrowingOnTheServerThreadIsNotNotStarted() {
        Economy throwing = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(),
                new Class<?>[] {Economy.class}, (proxy, method, args) -> {
                    throw new IllegalStateException("vault exploded");
                });
        BankEconomy bank = new VaultBankEconomy(() -> throwing, new EconomyThread(() -> true, Runnable::run));

        try {
            bank.withdraw(player("Alex"), 10);
            fail("expected the Vault exception to escape");
        } catch (BankEconomy.NotStarted wrong) {
            fail("a call that reached Vault is uncertain, not a clean refusal");
        } catch (IllegalStateException expected) {
            assertEquals("vault exploded", expected.getMessage());
        }
    }

    @Test
    public void missingProviderIsACleanFalseNotAnException() {
        BankEconomy bank = new VaultBankEconomy(() -> null, new EconomyThread(() -> true, Runnable::run));

        assertFalse(bank.withdraw(player("Alex"), 10));
        assertFalse(bank.deposit(player("Alex"), 10));
    }
}
