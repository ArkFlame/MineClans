package com.arkflame.mineclans.api;

import java.util.function.Supplier;

import org.bukkit.entity.Player;

import net.milkbowl.vault.economy.Economy;

/** A {@link BankEconomy} over a Vault {@link Economy} supplied on each call. A null Vault response counts as failure. */
final class VaultBankEconomy implements BankEconomy {
    private final Supplier<Economy> economy;

    VaultBankEconomy(Supplier<Economy> economy) {
        this.economy = economy;
    }

    @Override
    public boolean has(Player player, double amount) {
        return economy.get().has(player, amount);
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        return ClanBankOps.succeeded(economy.get().withdrawPlayer(player, amount));
    }

    @Override
    public boolean deposit(Player player, double amount) {
        return ClanBankOps.succeeded(economy.get().depositPlayer(player, amount));
    }
}
