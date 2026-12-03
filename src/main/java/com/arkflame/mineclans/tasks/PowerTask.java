package com.arkflame.mineclans.tasks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.FactionPlayer;

public class PowerTask implements Runnable {
    private static final int POWER_UPDATE_INTERVAL = 20 * 60 * 2; // 2 minutes
    private static final double POWER_PER_HOUR = 4; // Power to give per hour

    public static double getPowerPerUpdate(Player player) {
        FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager().getIfCached(player.getUniqueId());
        return getPowerPerUpdate(player, factionPlayer);
    }

    private static double getPowerPerUpdate(Player player, FactionPlayer factionPlayer) {
        double rankMultiplier = MineClans.getInstance().getPowerMultiplier(player);
        return regenPerUpdate(rankMultiplier, factionPlayer != null ? factionPlayer.getPower() : 0.0);
    }

    /**
     * Pure regen formula: hourly rate scaled to one update interval, by the rank multiplier, doubled while the
     * faction power is negative. No Bukkit or plugin state, so it can be measured directly.
     */
    static double regenPerUpdate(double rankMultiplier, double factionPower) {
        double negativeMultiplier = factionPower < 0 ? 2 : 1;
        double multiplier = (double) POWER_UPDATE_INTERVAL / 20 / 60 / 60;
        return POWER_PER_HOUR * multiplier * rankMultiplier * negativeMultiplier;
    }

    @Override
    public void run() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return;
        }
        Map<FactionPlayer, Double> updates = new ConcurrentHashMap<>();
        List<CompletableFuture<?>> checks = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            // Skip players without a cached profile; preloading them every two
            // minutes only thrashes the database pool.
            FactionPlayer cached = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
            if (cached == null) {
                continue;
            }
            checks.add(plugin.getSchedulerProvider().callSyncForEntity(player, () -> {
                if (player.isOnline()) {
                    FactionPlayer factionPlayer = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
                    if (factionPlayer != null) {
                        updates.put(factionPlayer, getPowerPerUpdate(player, factionPlayer));
                    }
                }
                return null;
            }).exceptionally(error -> {
                plugin.getLogger().log(Level.WARNING, "Could not check player power regeneration", error);
                return null;
            }));
        }
        if (checks.isEmpty()) {
            return;
        }
        CompletableFuture.allOf(checks.toArray(new CompletableFuture<?>[0])).thenCompose(ignored ->
                updates.isEmpty() ? CompletableFuture.completedFuture(null)
                        : plugin.getDatabaseExecutor().run(() -> plugin.getAPI().regeneratePower(updates)))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "Could not save power regeneration", error);
                    return null;
                });
    }

    public static com.arkflame.mineclans.scheduler.ScheduledTaskHandle start() {
        if (MineClans.scheduler() == null) {
            return com.arkflame.mineclans.scheduler.ScheduledTaskHandle.noop();
        }
        return MineClans.scheduler().runTaskTimer(new PowerTask(), POWER_UPDATE_INTERVAL, POWER_UPDATE_INTERVAL);
    }
}
