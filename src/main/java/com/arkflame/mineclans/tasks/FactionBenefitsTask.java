package com.arkflame.mineclans.tasks;

import java.util.Collection;
import java.util.Iterator;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

public class FactionBenefitsTask implements Runnable {
    private final Collection<UUID> toUpdate = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean updating = new AtomicBoolean(false);
    private ScheduledTaskHandle handle;

    public void scheduleUpdate(UUID uuid) {
        if (uuid != null) {
            this.toUpdate.add(uuid);
        }
    }

    @Override
    public void run() {
        if (toUpdate.isEmpty() || !updating.compareAndSet(false, true)) {
            return;
        }
        try {
            // Remove each entry as it is taken: a bulk removeAll of a snapshot would also
            // drop UUIDs queued by another thread after the snapshot was copied.
            Iterator<UUID> pending = toUpdate.iterator();
            while (pending.hasNext()) {
                UUID uuid = pending.next();
                pending.remove();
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
            updating.set(false);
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
