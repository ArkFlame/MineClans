package com.arkflame.mineclans.services;

import java.util.UUID;

import com.arkflame.mineclans.services.CreationFeeService.Charge;

/**
 * The clan creation fee rules without Bukkit, Vault or the database: one charge per creation, a payback when the clan
 * is not saved, a record of what the clan paid, and a single refund on disband. The economy and the clan feature store
 * are injected so tests can pass in-memory fakes; {@link CreationFeeService} supplies the real Vault and DAO adapters.
 */
public final class CreationFeeLedger {
    /** Clan feature key holding the amount the clan paid. */
    static final String KEY_PAID = "paid";
    /** Clan feature key set once the paid amount has been handed back, so a second disband pays nothing. */
    static final String KEY_REFUNDED = "refunded";

    /** The money side: a Vault economy in production, a map in tests. */
    public interface Economy {
        boolean has(UUID player, double amount);

        boolean withdraw(UUID player, double amount);

        boolean deposit(UUID player, double amount);
    }

    /** The clan side: one feature value per clan and key; a null value removes the key. */
    public interface Store {
        String read(UUID clan, String key);

        void write(UUID clan, String key, String value);
    }

    /** What happened to the fee after the create attempt. */
    public enum Settlement { NOT_CHARGED, KEPT, RETURNED, RETURN_FAILED }

    private final Economy economy;
    private final Store store;

    /** A null economy means Vault is not available. */
    public CreationFeeLedger(Economy economy, Store store) {
        this.economy = economy;
        this.store = store;
    }

    /** The fee applies only when the switch is on and the cost is positive. */
    public static boolean active(boolean switchOn, double cost) {
        return switchOn && cost > 0;
    }

    /** Creator's thread, before the clan is created. Withdraws the fee exactly once when it returns PAID. */
    public Charge charge(UUID player, boolean switchOn, double cost) {
        boolean on = active(switchOn, cost);
        boolean hasEconomy = economy != null;
        boolean canAfford = on && hasEconomy && economy.has(player, cost);
        Charge decision = CreationFeeService.decide(on, hasEconomy, canAfford);
        if (decision != Charge.PAID) {
            return decision;
        }
        return economy.withdraw(player, cost) ? Charge.PAID : Charge.INSUFFICIENT;
    }

    /** Pays {@code amount} back to the player's wallet. False when there is no economy or the deposit failed. */
    public boolean giveBack(UUID player, double amount) {
        if (economy == null || !(amount > 0)) {
            return false;
        }
        return economy.deposit(player, amount);
    }

    /**
     * Creator's thread, after the create. Keeps the fee when the clan was saved, otherwise pays it back. The caller
     * records a kept fee with {@link #recordPaid} on the database thread.
     */
    public Settlement settle(UUID player, boolean clanSaved, Charge charge, double fee) {
        if (charge != Charge.PAID) {
            return Settlement.NOT_CHARGED;
        }
        if (clanSaved) {
            return Settlement.KEPT;
        }
        return giveBack(player, fee) ? Settlement.RETURNED : Settlement.RETURN_FAILED;
    }

    /** Database thread: remembers what the new clan paid. */
    public void recordPaid(UUID clan, double amount) {
        store.write(clan, KEY_PAID, String.valueOf(amount));
    }

    /**
     * Database thread, inside a disband, before the clan rows go: the amount owed back. Zero when refunds are off,
     * nothing was recorded, or the amount was already handed out. Claiming writes a marker, so a second call pays
     * nothing.
     */
    public double claimRefund(UUID clan, boolean refundOnDisband) {
        if (!refundOnDisband) {
            return 0;
        }
        if (store.read(clan, KEY_REFUNDED) != null) {
            return 0;
        }
        double amount = CreationFeeService.refundFor(store.read(clan, KEY_PAID), true);
        if (amount > 0) {
            store.write(clan, KEY_REFUNDED, "1");
        }
        return amount;
    }

    /** The owner gets the fee back; a clan with no recorded owner falls back to the player who disbanded it. */
    public static UUID refundRecipient(UUID owner, UUID disbandingLeader) {
        return owner != null ? owner : disbandingLeader;
    }
}
