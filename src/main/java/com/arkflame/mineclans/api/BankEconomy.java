package com.arkflame.mineclans.api;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

/**
 * Vault money movement used by {@link ClanBankOps}. The default reads the live Vault economy on every call, so a
 * reload of Vault is picked up; tests pass a fake.
 *
 * <p>Each money method has three possible outcomes, and {@link ClanBankOps} classifies them this way:
 * <ul>
 * <li>returns {@code true}: Vault reported success. The money moved.</li>
 * <li>returns {@code false}: a clean refusal. Vault answered failure, or no provider is installed. Nothing moved.</li>
 * <li>throws {@link NotStarted}: the call was refused before Vault ran it (the server thread hop was rejected). Nothing
 * moved, so it is a clean refusal too.</li>
 * <li>throws any other {@link RuntimeException}: Vault may have run the call before it failed. The money may have
 * moved, so the outcome is UNCERTAIN and the caller must not roll it back.</li>
 * </ul>
 */
interface BankEconomy {
    boolean has(Player player, double amount);

    /** True only when Vault reported success. */
    boolean withdraw(Player player, double amount);

    /** True only when Vault reported success. */
    boolean deposit(Player player, double amount);

    /**
     * Thrown when a money call was refused before it reached Vault, so no money moved. Distinct from an ordinary
     * RuntimeException, which means Vault may already have acted.
     */
    final class NotStarted extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotStarted(Throwable cause) {
            super("economy call refused before it started", cause);
        }
    }

    /** The live Vault economy, read through the plugin singleton each time. */
    static BankEconomy vault() {
        return new VaultBankEconomy(() -> MineClans.getInstance().getVaultEconomy());
    }
}
