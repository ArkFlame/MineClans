package com.arkflame.mineclans.services;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.services.RenameRules.Charge;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/**
 * Vault cost of /f rename, set by rename.yml {@code cost}. Called from the database lane; every wallet call hops to the
 * server thread through {@link EconomyThread}, the same way the creation fee does. The decision is {@link RenameRules}.
 */
public final class RenameCharge {
    private final EconomyThread thread;
    private final Supplier<Economy> vault;
    private final Function<UUID, OfflinePlayer> players;

    public RenameCharge(MineClans plugin) {
        this(EconomyThread.server(), plugin::getVaultEconomy, Bukkit::getOfflinePlayer);
    }

    RenameCharge(EconomyThread thread, Supplier<Economy> vault, Function<UUID, OfflinePlayer> players) {
        this.thread = thread;
        this.vault = vault;
        this.players = players;
    }

    /** Takes the cost from the renamer's wallet. A clean refusal (no economy, too little money, Vault says no) is a result. */
    public Charge charge(UUID player, double cost) {
        if (RenameRules.cost(cost) <= 0) {
            return Charge.FREE;
        }
        return thread.await(() -> {
            Economy economy = vault.get();
            if (economy == null) {
                return RenameRules.decideCharge(cost, false, false);
            }
            OfflinePlayer wallet = players.apply(player);
            Charge decided = RenameRules.decideCharge(cost, true, economy.has(wallet, cost));
            if (decided != Charge.PAID) {
                return decided;
            }
            EconomyResponse response = economy.withdrawPlayer(wallet, cost);
            return response.type == EconomyResponse.ResponseType.SUCCESS ? Charge.PAID : Charge.INSUFFICIENT;
        });
    }

    /** Gives a paid cost back when the rename did not happen. Returns false when Vault refuses the deposit. */
    public boolean refund(UUID player, double cost) {
        return thread.await(() -> {
            Economy economy = vault.get();
            return economy != null && economy.depositPlayer(players.apply(player), cost).type
                    == EconomyResponse.ResponseType.SUCCESS;
        });
    }
}
