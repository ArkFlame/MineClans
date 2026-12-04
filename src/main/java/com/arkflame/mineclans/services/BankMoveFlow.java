package com.arkflame.mineclans.services;

import java.util.concurrent.CompletableFuture;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.WithdrawResult;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.NumberUtil;

/**
 * One clan bank deposit or withdraw requested by a player, from {@code /f deposit}, {@code /f withdraw} or the chat
 * amount prompt. The move runs on the database lane through the async API, so the region thread never blocks on the
 * Vault call. The reply is sent once, by hopping back to the player's own thread.
 *
 * <p>Pure mapping lives here too: {@link #depositKey} and {@link #withdrawKey} turn a result into the message key
 * under {@code factions.deposit.} or {@code factions.withdraw.}, so the menu and the commands agree on every reply.
 */
public final class BankMoveFlow {

    /** Everything a bank move touches outside itself. The live host delegates to the plugin; tests pass fakes. */
    public interface Host {
        CompletableFuture<DepositResult> depositAsync(Player player, double amount);

        CompletableFuture<WithdrawResult> withdrawAsync(Player player, double amount);

        /** Runs the task on the player's own region or the server thread, inline when already there. */
        void onPlayerThread(Player player, Runnable task);

        /** Sends one already-coloured line to the player. */
        void send(Player player, String line);

        /** The message catalog text for this player and path. */
        String text(Player player, String path);
    }

    /** The plugin-backed host used by the commands and the chat prompt. */
    public static final Host LIVE = new Host() {
        @Override
        public CompletableFuture<DepositResult> depositAsync(Player player, double amount) {
            return MineClans.getInstance().getAPI().depositAsync(player, amount);
        }

        @Override
        public CompletableFuture<WithdrawResult> withdrawAsync(Player player, double amount) {
            return MineClans.getInstance().getAPI().withdrawAsync(player, amount);
        }

        @Override
        public void onPlayerThread(Player player, Runnable task) {
            MineClans.runForEntity(player, task);
        }

        @Override
        public void send(Player player, String line) {
            ChatColors.sendMessage(player, line);
        }

        @Override
        public String text(Player player, String path) {
            return MineClans.getInstance().getMessages(player).getText(path);
        }
    };

    private BankMoveFlow() {
    }

    /** Deposit from the wallet into the clan bank; the reply is sent once on the player's thread. */
    public static void deposit(Player player, double amount, Host host) {
        host.depositAsync(player, amount).whenComplete((result, error) -> host.onPlayerThread(player, () -> {
            String key = error != null ? "error" : depositKey(result);
            if (key == null) {
                return;
            }
            host.send(player, host.text(player, "factions.deposit." + key).replace("%amount%",
                    NumberUtil.formatBalance(amount)));
        }));
    }

    /** Withdraw from the clan bank into the wallet; the reply is sent once on the player's thread. */
    public static void withdraw(Player player, double amount, Host host) {
        host.withdrawAsync(player, amount).whenComplete((result, error) -> host.onPlayerThread(player, () -> {
            String key = error != null ? "error" : withdrawKey(result);
            if (key == null) {
                return;
            }
            String color = "success".equals(key) ? ChatColor.GREEN.toString() : ChatColor.RED.toString();
            host.send(player, color + host.text(player, "factions.withdraw." + key).replace("%amount%",
                    NumberUtil.formatBalance(amount)));
        }));
    }

    /** @return the message key for a deposit result; every outcome has one, and unknown or cancelled ones map to error */
    public static String depositKey(DepositResult result) {
        if (result == null || result.getResultType() == null) {
            return "error";
        }
        DepositResultType type = result.getResultType();
        switch (type) {
            case SUCCESS: return "success";
            case NOT_IN_FACTION: return "not_in_faction";
            case CLAN_GONE: return "clan_gone";
            case NO_PERMISSION: return "no_permission";
            case NO_MONEY: return "no_money";
            case INVALID_AMOUNT: return "invalid_amount";
            case NO_ECONOMY:
            case NO_VAULT: return "no_economy";
            case UNCERTAIN: return "uncertain";
            case ERROR:
            case CANCELLED:
            default: return "error";
        }
    }

    /** @return the message key for a withdraw result; every outcome has one, and unknown or cancelled ones map to error */
    public static String withdrawKey(WithdrawResult result) {
        if (result == null || result.getResultType() == null) {
            return "error";
        }
        WithdrawResultType type = result.getResultType();
        switch (type) {
            case SUCCESS: return "success";
            case NOT_IN_FACTION: return "not_in_faction";
            case CLAN_GONE: return "clan_gone";
            case NO_PERMISSION: return "no_permission";
            case INSUFFICIENT_FUNDS: return "insufficient_funds";
            case INVALID_AMOUNT: return "invalid_amount";
            case NO_ECONOMY:
            case NO_VAULT: return "no_economy";
            case UNCERTAIN: return "uncertain";
            case ERROR:
            case CANCELLED:
            default: return "error";
        }
    }
}
