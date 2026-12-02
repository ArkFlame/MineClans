package com.arkflame.mineclans.tasks;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.FactionPlayer;

public class PowerTask implements Runnable {
    private static final int POWER_UPDATE_INTERVAL = 20 * 60 * 2; // 2 minutes
    private static final double POWER_PER_HOUR = 4; // Power to give per hour

    public static double getPowerPerUpdate(Player player) {
        double rankMultiplier = MineClans.getInstance().getPowerMultiplier(player);
        double negativeMultiplier = hasNegativePower(player) ? 2 : 1;
        double multiplier = (double) POWER_UPDATE_INTERVAL / 20 / 60 / 60;
        return POWER_PER_HOUR * multiplier * rankMultiplier * negativeMultiplier;
    }

    private static boolean hasNegativePower(Player player) {
        FactionPlayer factionPlayer = MineClans.getInstance().getAPI().getFactionPlayer(player);
        return factionPlayer != null && factionPlayer.getPower() < 0;
    }

    @Override
    public void run() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        for (Player player : players) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            MineClans.runForEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                // Permission checks and the cached player lookup happen on the owning
                // region; the database save and Redis publish stay off the region thread.
                double amount = getPowerPerUpdate(player);
                FactionPlayer factionPlayer = MineClans.getInstance().getAPI().getFactionPlayer(player);
                if (factionPlayer == null) {
                    return;
                }
                MineClans.runAsync(() -> MineClans.getInstance().getAPI().updatePower(factionPlayer, amount, true));
            });
        }
    }

    public static void start() {
        if (MineClans.scheduler() == null) {
            return;
        }
        MineClans.scheduler().runTaskTimerAsync(new PowerTask(), POWER_UPDATE_INTERVAL, POWER_UPDATE_INTERVAL);
    }
}
