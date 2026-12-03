package com.arkflame.mineclans.tasks;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Pays periodic interest on every clan bank (bank-interest.yml). The timer runs off the
 * server tick and the database work runs on the database executor. Balances are read from
 * the database so clans that are not cached also earn interest; cached copies are adjusted
 * by the same delta so deposits made in the meantime are kept.
 */
public final class BankInterestTask {
    private static final long TICKS_PER_MINUTE = 20L * 60L;
    /** Banklog actor for interest: there is no player behind it. */
    static final UUID INTEREST_ACTOR = new UUID(0L, 0L);
    static final String INTEREST_ACTOR_NAME = "Interest";
    /** Banklog action key; the label lives under features.banklog.interest in the catalogs. */
    static final String INTEREST_ACTION = "interest";

    private final MineClans plugin;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ScheduledTaskHandle handle;

    public BankInterestTask(MineClans plugin) {
        this.plugin = plugin;
    }

    /** Returns the balance after one interest period, capped by {@code cap} when cap is positive. */
    public static double grow(double balance, double ratePercent, double cap) {
        if (!Double.isFinite(balance) || balance <= 0.0 || !Double.isFinite(ratePercent) || ratePercent <= 0.0) {
            return balance;
        }
        double grown = balance + balance * (ratePercent / 100.0);
        if (cap > 0.0 && Double.isFinite(cap)) {
            // A balance already above the cap keeps its value; interest never takes money away.
            grown = Math.max(balance, Math.min(grown, cap));
        }
        return grown;
    }

    public void register() {
        if (!plugin.getConfigService().isEnabled("bank-interest") || MineClans.scheduler() == null) {
            return;
        }
        long minutes = Math.max(1L, plugin.getConfigService().getLong("bank-interest", "interval-minutes", 60L));
        long ticks = minutes * TICKS_PER_MINUTE;
        handle = MineClans.scheduler().runTaskTimerAsync(this::tick, ticks, ticks);
    }

    /** Cancels the repeating payout; safe to call more than once. */
    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }

    private void tick() {
        // One payout at a time: a second run that overlapped the first would pay interest on the same balances twice.
        if (!running.compareAndSet(false, true)) {
            return;
        }
        plugin.getDatabaseExecutor().run(this::payInterest).whenComplete((ignored, error) -> {
            running.set(false);
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not pay clan bank interest", error);
            }
        });
    }

    /** Runs on the database executor. */
    private void payInterest() {
        double rate = plugin.getConfigService().getDouble("bank-interest", "rate-percent", 0.0);
        double cap = plugin.getConfigService().getDouble("bank-interest", "max-balance", 0.0);
        if (rate <= 0.0) {
            return;
        }
        FactionDAO dao = plugin.getDatabaseProvider().getFactionDAO();
        boolean logged = plugin.getConfigService().isEnabled("banklog");
        long now = System.currentTimeMillis();
        List<Map.Entry<UUID, Double>> balances = new ArrayList<>();
        dao.loadBalances((id, balance) -> balances.add(new AbstractMap.SimpleImmutableEntry<>(id, balance)));
        for (Map.Entry<UUID, Double> entry : balances) {
            double before = entry.getValue();
            double after = grow(before, rate, cap);
            if (Double.compare(after, before) == 0) {
                continue;
            }
            // One clan appears once in loadBalances, so this is one aggregated row per clan per run.
            dao.addToBalance(entry.getKey(), after - before);
            if (logged) {
                plugin.getDatabaseProvider().getBankLogDAO().insert(entry.getKey(), INTEREST_ACTOR,
                        INTEREST_ACTOR_NAME, INTEREST_ACTION, after - before, now);
            }
            Faction cached = plugin.getFactionManager().getFactionIfCached(entry.getKey());
            if (cached != null) {
                // Same lock the war settlement uses, so a deposit on the server thread is not overwritten.
                synchronized (cached) {
                    cached.setBalance(cached.getBalance() + (after - before));
                }
            }
        }
    }
}
