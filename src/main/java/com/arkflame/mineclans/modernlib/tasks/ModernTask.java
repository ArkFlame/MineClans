package com.arkflame.mineclans.modernlib.tasks;

import org.bukkit.plugin.Plugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

public abstract class ModernTask implements Runnable {
    private Plugin plugin;
    private long time;
    private boolean async;
    private ScheduledTaskHandle handle;

    public ModernTask(Plugin plugin, long time, boolean async) {
        this.plugin = plugin;
        this.time = time;
        this.async = async;
    }

    public void register() {
        SchedulerProvider scheduler = MineClans.scheduler();
        if (scheduler == null) {
            return;
        }
        cancel();
        if (async) {
            handle = scheduler.runTaskTimerAsync(this, time, time);
        } else {
            handle = scheduler.runTaskTimer(this, time, time);
        }
    }

    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }

    public Plugin getPlugin() {
        return plugin;
    }
}
