package com.arkflame.mineclans.api;

import java.util.function.Supplier;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;

/**
 * A {@link BankEconomy} over a Vault {@link Economy} supplied on each call. A null Vault response counts as failure.
 * Every Vault call runs on the server thread through {@link EconomyThread}. Each method here blocks until that thread
 * answers, so call it only from an async or database thread. Region and main-thread callers use the non-blocking
 * {@code MineClansAPI.withdrawAsync} and {@code depositAsync} instead.
 */
final class VaultBankEconomy implements BankEconomy {
    private final Supplier<Economy> economy;
    private final EconomyThread thread;

    VaultBankEconomy(Supplier<Economy> economy) {
        this(economy, EconomyThread.server());
    }

    VaultBankEconomy(Supplier<Economy> economy, EconomyThread thread) {
        this.economy = economy;
        this.thread = thread;
    }

    @Override
    public boolean has(Player player, double amount) {
        return thread.await(() -> economy.get().has(player, amount));
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        return thread.await(() -> ClanBankOps.succeeded(economy.get().withdrawPlayer(player, amount)));
    }

    @Override
    public boolean deposit(Player player, double amount) {
        return thread.await(() -> ClanBankOps.succeeded(economy.get().depositPlayer(player, amount)));
    }
}
