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

import net.milkbowl.vault.economy.Economy;

/**
 * Vault can throw, or be missing entirely. Neither may skip the clan rollback or the refund log, because the clan
 * has already been debited (withdraw) or the player has already been charged (deposit refund).
 */
public class ClanBankThrowingEconomyTest {

    /** A BankEconomy whose deposit throws after the clan was debited. */
    private static BankEconomy throwingDeposit() {
        return new BankEconomy() {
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
                throw new IllegalStateException("vault exploded");
            }
        };
    }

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
    }

    private static Capture attach(Logger logger) {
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

    @Test
    public void throwingDepositIsReportedAsFailedSoTheWithdrawRollbackRuns() {
        Logger logger = Logger.getLogger("bank-throw-deposit");
        Capture log = attach(logger);
        ClanBankOps ops = new ClanBankOps(null, throwingDeposit(), () -> logger);

        assertFalse(ops.depositOrFalse(player("Alex"), 25.0));
        assertEquals(1, log.records.size());
        assertEquals(Level.WARNING, log.records.get(0).getLevel());
    }

    @Test
    public void throwingRefundIsLoggedAtSevereInsteadOfEscaping() {
        Logger logger = Logger.getLogger("bank-throw-refund");
        Capture log = attach(logger);
        ClanBankOps ops = new ClanBankOps(null, throwingDeposit(), () -> logger);

        ops.refundFailedDeposit(player("Alex"), 25.0, "Rangers");

        boolean severe = false;
        for (LogRecord record : log.records) {
            severe |= record.getLevel() == Level.SEVERE && record.getMessage().contains("Alex");
        }
        assertTrue("the lost refund must be logged at severe with the player", severe);
    }

    @Test
    public void missingVaultProviderIsAFailedCallNotANullPointerException() {
        BankEconomy vault = new VaultBankEconomy(() -> null);

        assertFalse(vault.has(player("Alex"), 10));
        assertFalse(vault.withdraw(player("Alex"), 10));
        assertFalse(vault.deposit(player("Alex"), 10));
    }

    @Test
    public void vaultProviderStillWorksWhenPresent() {
        Economy none = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(),
                new Class<?>[] {Economy.class}, (proxy, method, args) -> method.getReturnType() == boolean.class
                        ? Boolean.FALSE : null);
        assertFalse(new VaultBankEconomy(() -> none).has(player("Alex"), 10));
    }
}
