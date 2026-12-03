package com.arkflame.mineclans.tasks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

public class FactionBenefitsTask implements Runnable {
    private final Collection<UUID> toUpdate = ConcurrentHashMap.newKeySet();
    private boolean updating = false;
    private ScheduledTaskHandle handle;

    public void scheduleUpdate(UUID uuid) {
        if (uuid != null) {
            this.toUpdate.add(uuid);
        }
    }

    @Override
    public void run() {
        if (updating || toUpdate.isEmpty()) {
            return;
        }
        try {
            updating = true;
            List<UUID> pending = new ArrayList<>(toUpdate);
            toUpdate.removeAll(pending);
            for (UUID uuid : pending) {
                Player player = Bukkit.getPlayer(uuid);
                if (player == null || !player.isOnline()) {
                    continue;
                }
                MineClans.runForEntity(player, () -> {
                    if (player.isOnline()) {
                        MineClans.getInstance().getFactionBenefitsManager().updateBenefits(uuid);
                    }
                });
            }
        } finally {
            updating = false;
        }
    }

    public void register() {
        if (MineClans.scheduler() == null) {
            return;
        }
        handle = MineClans.scheduler().runTaskTimerAsync(this, 20, 20);
    }

    /** Cancels the repeating update task; safe to call more than once. */
    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }
}
