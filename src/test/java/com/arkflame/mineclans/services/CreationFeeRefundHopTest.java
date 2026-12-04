package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.OfflinePlayer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;

/**
 * The disband refund must not look up the owner's Bukkit player on the caller's thread. The caller passes only the UUID;
 * the Bukkit lookup runs inside the server-thread hop, after the hop, and only when a Vault call will really be made.
 */
public class CreationFeeRefundHopTest {
    private static final String SERVER = "test-server-thread";
    private static final String ASYNC = "test-disband-caller";

    private ExecutorService server;
    private ExecutorService caller;
    /** Ordered trace: "hop", "lookup@thread", "deposit@thread". */
    private final List<String> trace = new ArrayList<>();
    private ResponseType response;
    private boolean vaultPresent;

    @Before
    public void start() {
        server = Executors.newSingleThreadExecutor(r -> new Thread(r, SERVER));
        caller = Executors.newSingleThreadExecutor(r -> new Thread(r, ASYNC));
        response = ResponseType.SUCCESS;
        vaultPresent = true;
    }

    @After
    public void stop() throws InterruptedException {
        caller.shutdownNow();
        server.shutdownNow();
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    private static boolean onServer() {
        return SERVER.equals(Thread.currentThread().getName());
    }

    private static String here() {
        return Thread.currentThread().getName();
    }

    private EconomyThread hop() {
        return new EconomyThread(CreationFeeRefundHopTest::onServer, task -> {
            trace.add("hop");
            server.execute(task);
        });
    }

    private Economy vault() {
        return (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[] { Economy.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("depositPlayer")) {
                        trace.add("deposit@" + here());
                        return new EconomyResponse(0, 0, response, null);
                    }
                    return null;
                });
    }

    private Function<UUID, OfflinePlayer> lookup() {
        return id -> {
            trace.add("lookup@" + here());
            return offline(id);
        };
    }

    private static OfflinePlayer offline(UUID id) {
        return (OfflinePlayer) Proxy.newProxyInstance(OfflinePlayer.class.getClassLoader(),
                new Class<?>[] { OfflinePlayer.class },
                (proxy, method, args) -> "getUniqueId".equals(method.getName()) ? id : null);
    }

    private CreationFeeService service(Function<UUID, OfflinePlayer> players) {
        Supplier<Economy> economy = () -> vaultPresent ? vault() : null;
        return new CreationFeeService(null, hop(), economy, players);
    }

    /** Runs the refund from the disbanding player's thread, as the disband callback does. */
    private boolean refundFromCallerThread(CreationFeeService fees, UUID owner, double amount) throws Exception {
        return caller.submit(() -> fees.giveBack(owner, amount)).get(5, TimeUnit.SECONDS);
    }

    @Test
    public void lookupHappensOnlyAfterTheHopOnTheServerThread() throws Exception {
        UUID owner = UUID.fromString("55555555-5555-5555-5555-555555555555");
        CreationFeeService fees = service(id -> {
            trace.add("lookup@" + here());
            return offline(id);
        });
        assertTrue(refundFromCallerThread(fees, owner, 25));
        assertEquals(java.util.Arrays.asList("hop", "lookup@" + SERVER, "deposit@" + SERVER), trace);
    }

    @Test
    public void callerThreadNeverBuildsTheOfflinePlayer() throws Exception {
        UUID owner = UUID.fromString("66666666-6666-6666-6666-666666666666");
        List<String> lookupThreads = new ArrayList<>();
        CreationFeeService fees = service(id -> {
            lookupThreads.add(here());
            return offline(id);
        });
        assertTrue(refundFromCallerThread(fees, owner, 10));
        assertEquals(Collections.singletonList(SERVER), lookupThreads);
    }

    @Test
    public void failedDepositReportsFalseAndStillLooksUpOnServerThread() throws Exception {
        response = ResponseType.FAILURE;
        UUID owner = UUID.fromString("77777777-7777-7777-7777-777777777777");
        CreationFeeService fees = service(lookup());
        assertFalse(refundFromCallerThread(fees, owner, 10));
        assertEquals(java.util.Arrays.asList("hop", "lookup@" + SERVER, "deposit@" + SERVER), trace);
    }

    @Test
    public void missingVaultProviderNeverLooksThePlayerUp() throws Exception {
        vaultPresent = false;
        UUID owner = UUID.fromString("88888888-8888-8888-8888-888888888888");
        CreationFeeService fees = service(lookup());
        assertFalse(refundFromCallerThread(fees, owner, 10));
        assertEquals(Collections.singletonList("hop"), trace);
    }

    @Test
    public void zeroAmountNeverHopsOrLooksUp() throws Exception {
        UUID owner = UUID.fromString("99999999-9999-9999-9999-999999999999");
        CreationFeeService fees = service(lookup());
        assertFalse(refundFromCallerThread(fees, owner, 0));
        assertTrue("nothing to pay back, so no hop and no lookup", trace.isEmpty());
    }

    /**
     * The region caller of the async refund must get its future back while the server thread is still busy. The
     * deposit only runs when the server thread is free, and then completes the future.
     */
    @Test
    public void asyncRefundReturnsAtOnceWhileServerThreadIsParked() throws Exception {
        UUID owner = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        CountDownLatch release = new CountDownLatch(1);
        server.execute(() -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        CreationFeeService fees = service(lookup());
        CompletableFuture<Boolean> refund = caller.submit(() -> fees.giveBackAsync(owner, 15))
                .get(5, TimeUnit.SECONDS);
        assertFalse("the caller got a pending future, not the result", refund.isDone());
        release.countDown();
        assertTrue(refund.get(5, TimeUnit.SECONDS));
        assertEquals(Arrays.asList("hop", "lookup@" + SERVER, "deposit@" + SERVER), trace);
    }

    @Test
    public void asyncRefundWithNothingToPayNeverHops() throws Exception {
        UUID owner = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        CreationFeeService fees = service(lookup());
        assertFalse(fees.giveBackAsync(owner, 0).get(5, TimeUnit.SECONDS));
        assertTrue("no hop and no lookup for a zero refund", trace.isEmpty());
    }
}
