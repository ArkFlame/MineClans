package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.bukkit.entity.Player;
import org.junit.Test;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/**
 * The deposit refund path and the Vault response handling, without a server. The economy and the logger are injected:
 * a fake {@link BankEconomy} controls each refund outcome, and a capturing handler reads the severe log line.
 */
public class ClanBankOpsRefundTest {

    private static final String CLAN = "Rangers";

    @Test
    public void successfulRefundLogsNothing() {
        FakeEconomy economy = new FakeEconomy(true);
        CapturingLog log = new CapturingLog("refund-ok");
        new ClanBankOps(null, economy, log::logger).refundFailedDeposit(player("Alex"), 250.0, CLAN);

        assertEquals(1, economy.deposits);
        assertTrue(log.records.isEmpty());
    }

    /** The money is lost when both the clan store and the refund fail. That must be logged, with who and how much. */
    @Test
    public void failedRefundIsLoggedAtSevereWithPlayerAmountAndClan() {
        FakeEconomy economy = new FakeEconomy(false);
        CapturingLog log = new CapturingLog("refund-fail");
        new ClanBankOps(null, economy, log::logger).refundFailedDeposit(player("Alex"), 250.0, CLAN);

        assertEquals(1, economy.deposits);
        assertEquals(1, log.records.size());
        LogRecord record = log.records.get(0);
        assertEquals(Level.SEVERE, record.getLevel());
        assertTrue(record.getMessage(), record.getMessage().contains("Alex"));
        assertTrue(record.getMessage(), record.getMessage().contains("250"));
        assertTrue(record.getMessage(), record.getMessage().contains(CLAN));
    }

    @Test
    public void nullVaultResponseIsAFailureNotAnException() {
        assertFalse(ClanBankOps.succeeded(null));
        assertFalse(ClanBankOps.succeeded(new EconomyResponse(0, 0, ResponseType.FAILURE, "no")));
        assertTrue(ClanBankOps.succeeded(new EconomyResponse(5, 10, ResponseType.SUCCESS, "")));
    }

    /**
     * The live default: a Vault economy whose deposit and withdraw answer null. The old code dereferenced the response
     * (`.type`) right after debiting the clan, so a null answer threw and lost the money. Now it is a plain failure.
     */
    @Test
    public void vaultNullResponsesAreFailuresOnTheDefaultEconomy() {
        Economy nullAnswers = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(),
                new Class<?>[] {Economy.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
        BankEconomy vault = new VaultBankEconomy(() -> nullAnswers);

        assertFalse(vault.deposit(player("Alex"), 10));
        assertFalse(vault.withdraw(player("Alex"), 10));
    }

    @Test
    public void vaultSuccessResponseIsASuccessOnTheDefaultEconomy() {
        Economy ok = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(),
                new Class<?>[] {Economy.class}, (proxy, method, args) -> {
                    if (method.getName().equals("depositPlayer") || method.getName().equals("withdrawPlayer")) {
                        return new EconomyResponse(10, 10, ResponseType.SUCCESS, "");
                    }
                    return method.getReturnType() == boolean.class ? true : null;
                });
        BankEconomy vault = new VaultBankEconomy(() -> ok);

        assertTrue(vault.deposit(player("Alex"), 10));
        assertTrue(vault.withdraw(player("Alex"), 10));
        assertTrue(vault.has(player("Alex"), 10));
    }

    /** A Player stub: only the name is read by the bank code under test. */
    private static Player player(String name) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getName().equals("getName")) {
                return name;
            }
            if (method.getName().equals("getUniqueId")) {
                return UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (method.getReturnType() == boolean.class) {
                return false;
            }
            return null;
        };
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class}, handler);
    }

    /** Records each deposit and answers with a fixed outcome. */
    private static final class FakeEconomy implements BankEconomy {
        private final boolean depositWorks;
        int deposits;

        FakeEconomy(boolean depositWorks) {
            this.depositWorks = depositWorks;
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
            return depositWorks;
        }
    }

    /** Captures what a named test logger writes, without the parent handlers printing to the console. */
    private static final class CapturingLog extends Handler {
        final List<LogRecord> records = new ArrayList<>();
        private final Logger logger;

        CapturingLog(String name) {
            this.logger = Logger.getLogger("ClanBankOpsRefundTest." + name);
            this.logger.setUseParentHandlers(false);
            this.logger.addHandler(this);
        }

        Logger logger() {
            return logger;
        }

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
    }
}
