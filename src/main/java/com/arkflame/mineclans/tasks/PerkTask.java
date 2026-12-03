package com.arkflame.mineclans.tasks;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Flushes buffered clan experience and re-applies purchased perks while
 * members stand in their own claims.
 */
public final class PerkTask implements Runnable {
    private ScheduledTaskHandle handle;

    @Override
    public void run() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.getPerkService().isEnabled()) {
            return;
        }
        plugin.getClanLevelService().flush();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(id);
            // Skip members whose clan owns no perks: scheduling a region task for them is wasted work.
            if (profile != null && plugin.getPerkService().mayApply(profile)) {
                MineClans.runForEntity(player, () -> {
                    if (player.isOnline()) {
                        plugin.getPerkService().apply(profile, player);
                    }
                });
            }
        }
    }

    public void register() {
        if (MineClans.scheduler() == null) {
            return;
        }
        long period = Math.max(20L, MineClans.getInstance().getConfigService()
                .getInt("perks", "apply-interval-seconds", 5) * 20L);
        handle = MineClans.scheduler().runTaskTimer(this, period, period);
    }

    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }
}
