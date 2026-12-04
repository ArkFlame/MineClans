package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.bukkit.entity.Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/**
 * Checks the Vault hop with a JDK proxy for {@link Economy}: every call the clan bank makes, including the refund on a
 * failed deposit, must run on the server thread even when the caller is an async thread.
 */
public class VaultBankEconomyHopTest {
    private static final String SERVER = "test-server-thread";

    private ExecutorService server;
    private final List<String> calledOn = new ArrayList<>();
    private ResponseType nextResponse;
    private RuntimeException nextFailure;

    @Before
    public void start() {
        server = Executors.newSingleThreadExecutor(r -> new Thread(r, SERVER));
        nextResponse = ResponseType.SUCCESS;
        nextFailure = null;
    }

    @After
    public void stop() throws InterruptedException {
        server.shutdownNow();
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static boolean onServer() {
        return SERVER.equals(Thread.currentThread().getName());
    }

    private Economy fakeVault() {
        return (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[] { Economy.class },
                (proxy, method, args) -> {
                    calledOn.add(method.getName() + "@" + Thread.currentThread().getName());
                    if (nextFailure != null) {
                        throw nextFailure;
                    }
                    if (method.getName().equals("has")) {
                        return true;
                    }
                    if (method.getName().equals("depositPlayer") || method.getName().equals("withdrawPlayer")) {
                        return nextResponse == null ? null : new EconomyResponse(0, 0, nextResponse, null);
                    }
                    return null;
                });
    }

    private VaultBankEconomy bank(Economy vault) {
        EconomyThread thread = new EconomyThread(VaultBankEconomyHopTest::onServer,
                server::execute);
        return new VaultBankEconomy(() -> vault, thread);
    }

    private static Player player() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] { Player.class },
                (proxy, method, args) -> null);
    }

    /** Runs the bank call from a plain non-server thread, the way an async continuation would. */
    private <T> T fromAsyncThread(java.util.function.Supplier<T> call) throws Exception {
        ExecutorService asyncThread = Executors.newSingleThreadExecutor(r -> new Thread(r, "async-worker"));
        try {
            Future<T> future = asyncThread.submit(call::get);
            return future.get(5, TimeUnit.SECONDS);
        } finally {
            asyncThread.shutdownNow();
        }
    }

    @Test
    public void depositFromAsyncThreadRunsOnServerThread() throws Exception {
        VaultBankEconomy economy = bank(fakeVault());
        assertTrue(fromAsyncThread(() -> economy.deposit(player(), 25)));
        assertEquals(java.util.Collections.singletonList("depositPlayer@" + SERVER), calledOn);
    }

    @Test
    public void withdrawAndBalanceCheckHopToo() throws Exception {
        VaultBankEconomy economy = bank(fakeVault());
        assertTrue(fromAsyncThread(() -> economy.has(player(), 10)));
        assertTrue(fromAsyncThread(() -> economy.withdraw(player(), 10)));
        assertEquals(2, calledOn.size());
        assertTrue(calledOn.get(0).endsWith("@" + SERVER));
        assertTrue(calledOn.get(1).endsWith("@" + SERVER));
    }

    @Test
    public void refundOnFailedDepositHopsToo() throws Exception {
        // ClanBankOps.refundFailedDeposit calls deposit again after the clan could not store the money.
        VaultBankEconomy economy = bank(fakeVault());
        nextResponse = ResponseType.FAILURE;
        assertFalse(fromAsyncThread(() -> economy.deposit(player(), 40)));
        assertEquals("depositPlayer@" + SERVER, calledOn.get(0));
    }

    @Test
    public void nullVaultResponseCountsAsFailure() throws Exception {
        VaultBankEconomy economy = bank(fakeVault());
        nextResponse = null;
        assertFalse(fromAsyncThread(() -> economy.deposit(player(), 5)));
        assertEquals("depositPlayer@" + SERVER, calledOn.get(0));
    }

    @Test
    public void vaultExceptionPropagatesToTheCaller() throws Exception {
        VaultBankEconomy economy = bank(fakeVault());
        IllegalStateException boom = new IllegalStateException("vault broke");
        nextFailure = boom;
        try {
            fromAsyncThread(() -> economy.withdraw(player(), 3));
            fail("expected the Vault failure to reach the caller");
        } catch (java.util.concurrent.ExecutionException expected) {
            assertSame(boom, expected.getCause());
        }
    }
}
