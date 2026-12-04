package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.api.results.WithdrawResult;

/**
 * The bank move flow through its {@link BankMoveFlow.Host} seam. Futures are completed by the test, standing in for the
 * database lane, and hops are queued until the test drains them, standing in for the region thread. No server, no
 * Mockito: the player is null because the fake host never dereferences it.
 */
public class BankMoveFlowTest {

    /** Records sent lines and the thread each one was sent on; the hop queue is drained by the test. */
    private static final class FakeHost implements BankMoveFlow.Host {
        final List<CompletableFuture<DepositResult>> deposits = new ArrayList<>();
        final List<CompletableFuture<WithdrawResult>> withdrawals = new ArrayList<>();
        final Deque<Runnable> hops = new ArrayDeque<>();
        final List<String> sent = new ArrayList<>();
        final List<String> sentOnThread = new ArrayList<>();
        int hopCount;

        @Override
        public CompletableFuture<DepositResult> depositAsync(Player player, double amount) {
            CompletableFuture<DepositResult> future = new CompletableFuture<>();
            deposits.add(future);
            return future;
        }

        @Override
        public CompletableFuture<WithdrawResult> withdrawAsync(Player player, double amount) {
            CompletableFuture<WithdrawResult> future = new CompletableFuture<>();
            withdrawals.add(future);
            return future;
        }

        @Override
        public void onPlayerThread(Player player, Runnable task) {
            hopCount++;
            hops.add(task);
        }

        @Override
        public void send(Player player, String line) {
            sent.add(line);
            sentOnThread.add(Thread.currentThread().getName());
        }

        @Override
        public String text(Player player, String path) {
            return "[" + path + "] %amount%";
        }

        void drain() {
            while (!hops.isEmpty()) {
                hops.poll().run();
            }
        }
    }

    private static DepositResult deposit(DepositResult.DepositResultType type) {
        return new DepositResult(type, 0);
    }

    private static WithdrawResult withdraw(WithdrawResult.WithdrawResultType type) {
        return new WithdrawResult(type, 0);
    }

    @Test
    public void depositCallsOnlyTheAsyncMoveAndSendsNothingUntilTheResultArrives() {
        FakeHost host = new FakeHost();
        BankMoveFlow.deposit(null, 50, host);

        assertEquals("exactly one async move was started", 1, host.deposits.size());
        assertTrue("nothing is sent while the move is still on the database lane", host.sent.isEmpty());
        assertEquals(0, host.hopCount);
    }

    @Test
    public void successfulDepositRepliesExactlyOnceAndOnlyAfterTheHop() {
        FakeHost host = new FakeHost();
        BankMoveFlow.deposit(null, 50, host);

        host.deposits.get(0).complete(deposit(DepositResult.DepositResultType.SUCCESS));
        assertTrue("completing the move must not send by itself; the hop comes first", host.sent.isEmpty());
        assertEquals("one hop back to the player", 1, host.hopCount);

        host.drain();
        assertEquals("the reply is sent exactly once", 1, host.sent.size());
        assertTrue(host.sent.get(0), host.sent.get(0).startsWith("[factions.deposit.success]"));
    }

    @Test
    public void replyIsSentOnTheHoppedThreadNotOnTheThreadThatCompletedTheMove() throws InterruptedException {
        FakeHost host = new FakeHost();
        BankMoveFlow.deposit(null, 10, host);

        Thread lane = new Thread(() -> host.deposits.get(0).complete(deposit(DepositResult.DepositResultType.SUCCESS)),
                "db-lane-test");
        lane.start();
        lane.join(5_000);
        assertTrue("the lane thread only queued the hop", host.sent.isEmpty());

        host.drain();
        assertEquals("the reply runs on the player's thread (the hop), not on the lane", 1, host.sent.size());
        assertEquals(Thread.currentThread().getName(), host.sentOnThread.get(0));
        assertTrue("the lane must not send", !"db-lane-test".equals(host.sentOnThread.get(0)));
    }

    @Test
    public void failedDepositRefusesWithItsOwnKeyAndNeverSaysSuccess() {
        FakeHost host = new FakeHost();
        BankMoveFlow.deposit(null, 40, host);

        host.deposits.get(0).complete(deposit(DepositResult.DepositResultType.NO_MONEY));
        host.drain();

        assertEquals(1, host.sent.size());
        assertTrue(host.sent.get(0), host.sent.get(0).contains("factions.deposit.no_money"));
        assertTrue(host.sent.get(0), !host.sent.get(0).contains("success"));
    }

    @Test
    public void exceptionalFutureSendsTheErrorLineOnce() {
        FakeHost host = new FakeHost();
        BankMoveFlow.deposit(null, 40, host);

        host.deposits.get(0).completeExceptionally(new IllegalStateException("db closed"));
        host.drain();

        assertEquals(1, host.sent.size());
        assertTrue(host.sent.get(0).contains("factions.deposit.error"));
    }

    @Test
    public void withdrawSuccessIsGreenAndRefusalsAreRed() {
        FakeHost host = new FakeHost();
        BankMoveFlow.withdraw(null, 5, host);
        host.withdrawals.get(0).complete(withdraw(WithdrawResult.WithdrawResultType.SUCCESS));
        host.drain();
        assertTrue(host.sent.get(0), host.sent.get(0).startsWith("§a"));

        BankMoveFlow.withdraw(null, 5, host);
        host.withdrawals.get(1).complete(withdraw(WithdrawResult.WithdrawResultType.INSUFFICIENT_FUNDS));
        host.drain();
        assertTrue(host.sent.get(1), host.sent.get(1).startsWith("§c"));
        assertTrue(host.sent.get(1).contains("factions.withdraw.insufficient_funds"));
    }

    @Test
    public void failedWithdrawSendsOneRefusalAndNoSuccess() {
        FakeHost host = new FakeHost();
        BankMoveFlow.withdraw(null, 5, host);
        host.withdrawals.get(0).complete(withdraw(WithdrawResult.WithdrawResultType.ERROR));
        host.drain();

        assertEquals(1, host.sent.size());
        assertTrue(host.sent.get(0).contains("factions.withdraw.error"));
    }

    @Test
    public void everyDepositOutcomeGetsAReplyNeverSilence() {
        for (DepositResult.DepositResultType type : DepositResult.DepositResultType.values()) {
            assertTrue("no reply key for " + type, BankMoveFlow.depositKey(deposit(type)) != null);
        }
        for (WithdrawResult.WithdrawResultType type : WithdrawResult.WithdrawResultType.values()) {
            assertTrue("no reply key for " + type, BankMoveFlow.withdrawKey(withdraw(type)) != null);
        }
    }

    @Test
    public void everyKeyMapsToAMessageOrNothing() {
        assertEquals("success", BankMoveFlow.depositKey(deposit(DepositResult.DepositResultType.SUCCESS)));
        assertEquals("error", BankMoveFlow.depositKey(null));
        assertEquals("success", BankMoveFlow.withdrawKey(withdraw(WithdrawResult.WithdrawResultType.SUCCESS)));
        assertEquals("error", BankMoveFlow.withdrawKey(null));
    }
}
