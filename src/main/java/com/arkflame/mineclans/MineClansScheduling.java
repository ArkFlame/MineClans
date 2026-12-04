package com.arkflame.mineclans;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.scheduler.SchedulerProvider;

/**
 * Thread and region dispatch used across the plugin: async work, region-owned entity and location tasks, and the
 * database-then-owner-thread hop. Every method is a no-op or a null-safe fallback while no plugin instance is
 * running. {@link MineClans} keeps its public static methods as delegates, so callers do not change.
 */
final class MineClansScheduling {

    private MineClansScheduling() {
    }

    static void runAsync(Runnable runnable) {
        SchedulerProvider provider = MineClans.scheduler();
        if (provider != null) {
            provider.runTaskAsync(runnable);
        }
    }

    static void runAsync(Runnable runnable, long delay) {
        SchedulerProvider provider = MineClans.scheduler();
        if (provider != null) {
            provider.runTaskLaterAsync(runnable, delay);
        }
    }

    static void runSync(Runnable runnable) {
        SchedulerProvider provider = MineClans.scheduler();
        if (provider != null) {
            provider.runTask(runnable);
        }
    }

    /**
     * Runs a task inline when the current thread already owns the entity's
     * region, otherwise dispatches it to the owning region.
     */
    static void runForEntity(Entity entity, Runnable task) {
        if (task == null) {
            return;
        }
        if (entity == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = MineClans.scheduler();
        if (provider == null) {
            return;
        }
        if (provider.isFolia() ? provider.isOwnedByCurrentRegion(entity) : provider.isPrimaryThread()) {
            task.run();
        } else {
            provider.runTaskForEntity(entity, task);
        }
    }

    static void runForEntityLater(Entity entity, Runnable task, long delay) {
        if (task == null) {
            return;
        }
        if (entity == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = MineClans.scheduler();
        if (provider != null) {
            provider.runTaskForEntity(entity, task, null, delay);
        }
    }

    static void runForLocation(Location location, Runnable task) {
        if (task == null) {
            return;
        }
        if (location == null) {
            runSync(task);
            return;
        }
        SchedulerProvider provider = MineClans.scheduler();
        if (provider != null) {
            provider.runTaskForLocation(location, task);
        }
    }

    static CompletableFuture<Boolean> teleport(Entity entity, Location location) {
        SchedulerProvider provider = MineClans.scheduler();
        if (provider == null || entity == null || location == null) {
            return CompletableFuture.completedFuture(false);
        }
        return provider.teleportAsync(entity, location);
    }

    /**
     * Runs database work on the dedicated database executor, then delivers the
     * result back on the entity's owning thread (region on Folia).
     */
    static <T> void runDatabaseThenForEntity(Entity entity, Callable<T> work, Consumer<T> callback) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getDatabaseExecutor() == null) {
            return;
        }
        plugin.getDatabaseExecutor().supply(work).whenComplete((value, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Database task failed", error);
                return;
            }
            if (entity instanceof Player && !((Player) entity).isOnline()) {
                return;
            }
            runForEntity(entity, () -> callback.accept(value));
        });
    }

    static boolean isFolia() {
        SchedulerProvider provider = MineClans.scheduler();
        return provider != null && provider.isFolia();
    }
}
