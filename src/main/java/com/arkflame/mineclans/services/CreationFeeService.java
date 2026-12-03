package com.arkflame.mineclans.services;

import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/**
 * Clan creation fee, switched by creation-fee.yml. The creator pays through Vault before the
 * clan is made, gets the fee back if creation fails, and the paid amount is kept as a clan
 * feature value so a disband can refund it. Money moves on the creator's region thread; the
 * record is written on the database executor, so no table is needed.
 */
public final class CreationFeeService {
    public static final String FEATURE = "creation-fee";
    private static final String KEY = "paid";

    /** What the creator must do before a clan is created. */
    public enum Charge { FREE, PAID, NO_ECONOMY, INSUFFICIENT }

    private final MineClans plugin;

    public CreationFeeService(MineClans plugin) {
        this.plugin = plugin;
    }

    /** True when the switch is on and a positive cost is set. */
    public boolean enabled() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled(FEATURE) && cost() > 0;
    }

    public double cost() {
        return plugin.getConfigService() == null ? 0 : plugin.getConfigService().getDouble(FEATURE, "cost", 0);
    }

    public boolean refundOnDisband() {
        return plugin.getConfigService() == null
                || plugin.getConfigService().getBoolean(FEATURE, "refund-on-disband", true);
    }

    /** Decides the charge from the switch, economy presence and balance. Pure. */
    static Charge decide(boolean enabled, boolean hasEconomy, boolean canAfford) {
        if (!enabled) {
            return Charge.FREE;
        }
        if (!hasEconomy) {
            return Charge.NO_ECONOMY;
        }
        return canAfford ? Charge.PAID : Charge.INSUFFICIENT;
    }

    /**
     * Amount to give back for a recorded fee. Zero when refunds are off, nothing was recorded,
     * or the record is not a positive number. Pure.
     */
    static double refundFor(String storedPaid, boolean refundOnDisband) {
        if (!refundOnDisband || storedPaid == null || storedPaid.isEmpty()) {
            return 0;
        }
        try {
            double paid = Double.parseDouble(storedPaid);
            return paid > 0 ? paid : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Creator's region thread, before the clan is created. Withdraws the fee when it returns PAID. */
    public Charge charge(Player player) {
        boolean on = enabled();
        Economy economy = on ? plugin.getVaultEconomy() : null;
        double cost = cost();
        boolean canAfford = economy != null && economy.has(player, cost);
        Charge decision = decide(on, economy != null, canAfford);
        if (decision != Charge.PAID) {
            return decision;
        }
        EconomyResponse response = economy.withdrawPlayer(player, cost);
        return response.type == EconomyResponse.ResponseType.SUCCESS ? Charge.PAID : Charge.INSUFFICIENT;
    }

    /** Creator's region thread: returns the fee after a creation that did not succeed. */
    public boolean giveBack(OfflinePlayer player, double amount) {
        Economy economy = plugin.getVaultEconomy();
        if (economy == null || amount <= 0) {
            return false;
        }
        return economy.depositPlayer(player, amount).type == EconomyResponse.ResponseType.SUCCESS;
    }

    /** Database executor: remembers what the new clan paid, so a later disband can refund it. */
    public void recordPaid(UUID factionId, double amount) {
        plugin.getDatabaseExecutor().run(() -> plugin.getDisbandTombstones().writeIfLive(factionId, () ->
                plugin.getDatabaseProvider().getFactionDAO().setFeature(factionId, FEATURE, KEY,
                        String.valueOf(amount))));
    }

    /**
     * Database executor, inside a disband and before the clan rows are removed: the amount the
     * leader is owed back. Zero when refunds are off.
     */
    public double refundOwedOnDisband(UUID factionId) {
        if (!refundOnDisband()) {
            return 0;
        }
        try {
            return refundFor(plugin.getDatabaseProvider().getFactionDAO().getFeatureValue(factionId, FEATURE, KEY),
                    true);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "MineClans could not read the clan creation fee", e);
            return 0;
        }
    }
}
