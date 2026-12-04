package com.arkflame.mineclans.services;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.services.CreationFeeLedger.Settlement;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/**
 * Clan creation fee, switched by creation-fee.yml. The creator pays through Vault before the
 * clan is made, gets the fee back if creation fails, and the paid amount is kept as a clan
 * feature value so a disband can refund it. Money moves on the creator's region thread; the
 * record is written on the database executor, so no table is needed. The rules live in
 * {@link CreationFeeLedger}; this class supplies the Vault and clan-feature adapters.
 */
public final class CreationFeeService {
    public static final String FEATURE = "creation-fee";

    /** What the creator must do before a clan is created. */
    public enum Charge { FREE, PAID, NO_ECONOMY, INSUFFICIENT }

    private final MineClans plugin;
    /** Vault wallet calls hop to the server thread: a disband refund runs on the owner's region on Folia. */
    private final EconomyThread thread;
    private final Supplier<Economy> vault;
    /**
     * Builds the Bukkit player for a wallet call. Only called inside the server-thread hop: Bukkit's offline lookup can
     * wait on a profile fetch, so it must not run on the caller's region thread or a database thread.
     */
    private final Function<UUID, OfflinePlayer> players;

    public CreationFeeService(MineClans plugin) {
        this(plugin, EconomyThread.server(), plugin::getVaultEconomy, Bukkit::getOfflinePlayer);
    }

    /** Injectable form for tests: the hop, the Vault source and the player lookup are all supplied by the caller. */
    CreationFeeService(MineClans plugin, EconomyThread thread, Supplier<Economy> vault,
            Function<UUID, OfflinePlayer> players) {
        this.plugin = plugin;
        this.thread = thread;
        this.vault = vault;
        this.players = players;
    }

    /** True when the switch is on and a positive cost is set. */
    public boolean enabled() {
        return CreationFeeLedger.active(switchOn(), cost());
    }

    public double cost() {
        return plugin.getConfigService() == null ? 0 : plugin.getConfigService().getDouble(FEATURE, "cost", 0);
    }

    public boolean refundOnDisband() {
        return plugin.getConfigService() == null
                || plugin.getConfigService().getBoolean(FEATURE, "refund-on-disband", true);
    }

    private boolean switchOn() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled(FEATURE);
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
        return ledger().charge(player.getUniqueId(), switchOn(), cost());
    }

    /**
     * Creator's region thread, after the create. Keeps the fee when the clan was saved (recorded on the database
     * executor) and otherwise pays it back to the creator's wallet.
     */
    public Settlement settle(Player player, UUID savedClan, CreationFeeService.Charge charge, double fee) {
        Settlement settlement = ledger().settle(player.getUniqueId(), savedClan != null, charge, fee);
        if (settlement == Settlement.KEPT) {
            recordPaid(savedClan, fee);
        }
        return settlement;
    }

    /**
     * Pays {@code amount} back to the wallet of {@code player}. Takes the UUID, not a Bukkit player, so the caller never
     * does an offline lookup on its own thread; the lookup happens inside the server-thread hop.
     */
    public boolean giveBack(UUID player, double amount) {
        return ledger().giveBack(player, amount);
    }

    /**
     * Non-blocking {@link #giveBack} for a caller on a region, entity or main thread: returns at once. The Vault
     * deposit runs on the server thread and the future completes there, so a continuation must hop back to its own
     * region. Completes false when the amount is not positive, there is no economy, or the deposit failed.
     */
    public CompletableFuture<Boolean> giveBackAsync(UUID player, double amount) {
        if (!(amount > 0)) {
            return CompletableFuture.completedFuture(false);
        }
        return thread.call(() -> depositNow(player, amount));
    }

    /** Runs the Vault deposit. Only called on the server thread (inside a hop). */
    private boolean depositNow(UUID player, double amount) {
        Economy economy = vault.get();
        return economy != null && economy.depositPlayer(players.apply(player), amount).type
                == EconomyResponse.ResponseType.SUCCESS;
    }

    /** Database executor: remembers what the new clan paid, so a later disband can refund it. */
    public void recordPaid(UUID factionId, double amount) {
        plugin.getDatabaseExecutor().run(() -> plugin.getDisbandTombstones().writeIfLive(factionId, () ->
                ledger().recordPaid(factionId, amount)));
    }

    /**
     * Database executor, inside a disband and before the clan rows are removed: the amount the owner is owed back,
     * claimed once. Zero when refunds are off.
     */
    public double refundOwedOnDisband(UUID factionId) {
        try {
            return ledger().claimRefund(factionId, refundOnDisband());
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "MineClans could not read the clan creation fee", e);
            return 0;
        }
    }

    private CreationFeeLedger ledger() {
        return new CreationFeeLedger(new VaultEconomy(), new FeatureStore());
    }

    /** Vault wallet access. A missing Vault provider reads as no economy. */
    private final class VaultEconomy implements CreationFeeLedger.Economy {
        @Override
        public boolean has(UUID player, double amount) {
            return thread.await(() -> {
                Economy economy = vault.get();
                return economy != null && economy.has(players.apply(player), amount);
            });
        }

        @Override
        public boolean withdraw(UUID player, double amount) {
            return thread.await(() -> {
                Economy economy = vault.get();
                return economy != null && economy.withdrawPlayer(players.apply(player), amount).type
                        == EconomyResponse.ResponseType.SUCCESS;
            });
        }

        @Override
        public boolean deposit(UUID player, double amount) {
            return thread.await(() -> depositNow(player, amount));
        }
    }

    /** Clan feature values in the factions feature table. */
    private final class FeatureStore implements CreationFeeLedger.Store {
        @Override
        public String read(UUID clan, String key) {
            return plugin.getDatabaseProvider().getFactionDAO().getFeatureValue(clan, FEATURE, key);
        }

        @Override
        public void write(UUID clan, String key, String value) {
            plugin.getDatabaseProvider().getFactionDAO().setFeature(clan, FEATURE, key, value);
        }
    }
}
