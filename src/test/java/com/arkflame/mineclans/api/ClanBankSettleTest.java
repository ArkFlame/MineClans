package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.api.ClanBankOps.PayOutcome;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;

/**
 * The money paths after a clan has been charged or debited: a deposit whose clan store throws, and a withdrawal whose
 * Vault payment throws or is refused. Uses the injected {@link BankEconomy} seam, so no server is needed.
 */
public class ClanBankSettleTest {

    private static final String CLAN = "Rangers";

    /** Deposit behaviour of the fake economy. */
    private enum Mode { OK, REFUSED, THROWS }

    @Test
    public void storeThatThrowsRefundsThePlayerAndLogsSevereOnce() {
        FakeEconomy economy = new FakeEconomy(Mode.OK);
        CapturingLog log = new CapturingLog("settle-store-throws");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        boolean stored = ops.storeDeposit(player("Alex"), 250.0, CLAN, () -> {
            throw new IllegalStateException("clan store is down");
        });

        assertFalse(stored);
        assertEquals("the player is refunded once", 1, economy.deposits);
        assertEquals("one severe line for the throw", 1, log.severeCount());
        String message = log.severeMessages().get(0);
        assertTrue(message, message.contains("Alex"));
        assertTrue(message, message.contains("250"));
        assertTrue(message, message.contains(CLAN));
        log.detach();
    }

    @Test
    public void storeThatReturnsFalseRefundsWithoutAnySevereLine() {
        FakeEconomy economy = new FakeEconomy(Mode.OK);
        CapturingLog log = new CapturingLog("settle-store-false");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        assertFalse(ops.storeDeposit(player("Alex"), 250.0, CLAN, () -> false));

        assertEquals(1, economy.deposits);
        assertEquals(0, log.severeCount());
        log.detach();
    }

    @Test
    public void storeThatSucceedsKeepsTheMoneyAndRefundsNothing() {
        FakeEconomy economy = new FakeEconomy(Mode.OK);
        CapturingLog log = new CapturingLog("settle-store-ok");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        assertTrue(ops.storeDeposit(player("Alex"), 250.0, CLAN, () -> true));

        assertEquals(0, economy.deposits);
        assertEquals(0, log.severeCount());
        log.detach();
    }

    @Test
    public void withdrawPaymentThatThrowsIsUncertainNotRolledBack() {
        FakeEconomy economy = new FakeEconomy(Mode.THROWS);
        CapturingLog log = new CapturingLog("settle-pay-throws");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 75.0, CLAN);

        assertEquals(PayOutcome.UNKNOWN, outcome);
        assertFalse("an uncertain payment must not roll the debit back", ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.UNCERTAIN, ClanBankOps.resultAfterPayment(outcome));
        assertEquals(1, log.severeCount());
        String message = log.severeMessages().get(0);
        assertTrue(message, message.contains("player=Alex"));
        assertTrue(message, message.contains("amount=75.0"));
        assertTrue(message, message.contains("clan=" + CLAN));
        log.detach();
    }

    @Test
    public void withdrawPaymentRefusedByVaultIsRolledBack() {
        FakeEconomy economy = new FakeEconomy(Mode.REFUSED);
        CapturingLog log = new CapturingLog("settle-pay-refused");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 75.0, CLAN);

        assertEquals(PayOutcome.REFUSED, outcome);
        assertTrue("a refused payment rolls the debit back", ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.ERROR, ClanBankOps.resultAfterPayment(outcome));
        assertEquals("no severe line: Vault answered, nothing was lost", 0, log.severeCount());
        log.detach();
    }

    @Test
    public void withdrawPaymentThatSucceedsIsSuccess() {
        FakeEconomy economy = new FakeEconomy(Mode.OK);
        CapturingLog log = new CapturingLog("settle-pay-ok");
        ClanBankOps ops = new ClanBankOps(null, economy, log::logger);

        PayOutcome outcome = ops.payWithdrawal(player("Alex"), 75.0, CLAN);

        assertEquals(PayOutcome.PAID, outcome);
        assertFalse(ClanBankOps.rollsBack(outcome));
        assertEquals(WithdrawResultType.SUCCESS, ClanBankOps.resultAfterPayment(outcome));
        assertEquals(0, log.severeCount());
        log.detach();
    }

    private static Player player(String name) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("getName".equals(method.getName())) {
                        return name;
                    }
                    if ("toString".equals(method.getName())) {
                        return name;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static final class FakeEconomy implements BankEconomy {
        private final Mode mode;
        int deposits;

        FakeEconomy(Mode mode) {
            this.mode = mode;
        }

        @Override
        public boolean has(Player player, double amount) {
            return true;
        }

        @Override
        public boolean withdraw(Player player, double amount) {
            return true;
        }

        @Override
        public boolean deposit(Player player, double amount) {
            deposits++;
            if (mode == Mode.THROWS) {
                throw new IllegalStateException("vault threw after crediting");
            }
            return mode == Mode.OK;
        }
    }

    /** Captures severe records from a private logger, so the test can count them. */
    private static final class CapturingLog extends Handler {
        private final Logger logger;
        private final List<LogRecord> records = new ArrayList<>();

        CapturingLog(String name) {
            this.logger = Logger.getLogger("ClanBankSettleTest." + name);
            this.logger.setUseParentHandlers(false);
            this.logger.addHandler(this);
        }

        Logger logger() {
            return logger;
        }

        int severeCount() {
            return severeMessages().size();
        }

        List<String> severeMessages() {
            List<String> messages = new ArrayList<>();
            for (LogRecord record : records) {
                if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    messages.add(record.getMessage());
                }
            }
            return messages;
        }

        void detach() {
            logger.removeHandler(this);
        }

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() throws SecurityException {
        }
    }
}
