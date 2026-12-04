package com.arkflame.mineclans.api;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

/**
 * Vault money movement used by {@link ClanBankOps}. The default reads the live Vault economy on every call, so a
 * reload of Vault is picked up; tests pass a fake.
 */
interface BankEconomy {
    boolean has(Player player, double amount);

    /** True only when Vault reported success. */
    boolean withdraw(Player player, double amount);

    /** True only when Vault reported success. */
    boolean deposit(Player player, double amount);

    /** The live Vault economy, read through the plugin singleton each time. */
    static BankEconomy vault() {
        return new VaultBankEconomy(() -> MineClans.getInstance().getVaultEconomy());
    }
}
