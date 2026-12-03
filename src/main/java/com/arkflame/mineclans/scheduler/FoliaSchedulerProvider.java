package com.arkflame.mineclans.scheduler;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * {@link SchedulerProvider} for Folia servers.
 * <p>
 * Folia's scheduler classes are not available at compile time because the
 * plugin compiles against the Spigot API. All access therefore goes through
 * cached {@link Method} instances resolved when this provider is created.
 */
public final class FoliaSchedulerProvider implements SchedulerProvider {

    /**
     * Prefix of the Folia scheduler classes.
     */
    private static final String SCHEDULER_PACKAGE = "io.papermc.paper.threadedregions.scheduler.";

    /**
     * Milliseconds in one server tick.
     */
    private static final long MILLIS_PER_TICK = 50L;

    /**
     * The plugin owning all scheduled tasks.
     */
    private final Plugin plugin;

    /**
     * The server exposing the Folia schedulers.
     */
    private final Server server;

    /**
     * The global region scheduler.
     */
    private final Object globalRegionScheduler;

    /**
     * The region scheduler.
     */
    private final Object regionScheduler;

    /**
     * The async scheduler.
     */
    private final Object asyncScheduler;

    private final Method globalRun;
    private final Method globalRunDelayed;
    private final Method globalRunAtFixedRate;
    private final Method globalCancelTasks;

    private final Method regionExecuteChunk;
    private final Method regionExecuteLocation;
    private final Method regionRunDelayed;
    private final Method regionRunAtFixedRate;

    /**
     * The region scheduler cancel method, or null when the server does not provide it.
     */
    private final Method regionCancelTasks;

    private final Method asyncRunNow;
    private final Method asyncRunDelayed;
    private final Method asyncRunAtFixedRate;
    private final Method asyncCancelTasks;

    private final Method entityGetScheduler;
    private final Method entityRun;
    private final Method entityRunDelayed;
    private final Method entityRunAtFixedRate;
    private final Method taskCancel;

    private final Method entityTeleportAsync;
    private final Method entityTeleportAsyncWithCause;
    private final Method serverOwnedByEntity;
    private final Method serverOwnedByLocation;

    /**
     * Creates a provider by resolving all Folia scheduler methods.
     *
     * @param plugin the plugin owning all scheduled tasks
     * @param server the server providing the Folia schedulers
     * @throws IllegalStateException if a required Folia method is missing
     */
    public FoliaSchedulerProvider(final Plugin plugin, final Server server) {
        this.plugin = plugin;
        this.server = server;
        this.globalRegionScheduler = getScheduler(server, "getGlobalRegionScheduler");
        this.regionScheduler = getScheduler(server, "getRegionScheduler");
        this.asyncScheduler = getScheduler(server, "getAsyncScheduler");

        final Class<?> globalSchedulerClass = loadClass(SCHEDULER_PACKAGE + "GlobalRegionScheduler");
        globalRun = requireMethod(globalSchedulerClass, "run", Plugin.class, Consumer.class);
        globalRunDelayed = requireMethod(globalSchedulerClass, "runDelayed", Plugin.class, Consumer.class, long.class);
        globalRunAtFixedRate = requireMethod(globalSchedulerClass, "runAtFixedRate", Plugin.class, Consumer.class,
                long.class, long.class);
        globalCancelTasks = requireMethod(globalSchedulerClass, "cancelTasks", Plugin.class);

        final Class<?> regionSchedulerClass = loadClass(SCHEDULER_PACKAGE + "RegionScheduler");
        regionExecuteChunk = requireMethod(regionSchedulerClass, "execute", Plugin.class, World.class, int.class,
                int.class, Runnable.class);
        regionExecuteLocation = requireMethod(regionSchedulerClass, "execute", Plugin.class, Location.class,
                Runnable.class);
        regionRunDelayed = requireMethod(regionSchedulerClass, "runDelayed", Plugin.class, Location.class,
                Consumer.class, long.class);
        regionRunAtFixedRate = requireMethod(regionSchedulerClass, "runAtFixedRate", Plugin.class, Location.class,
                Consumer.class, long.class, long.class);
        regionCancelTasks = optionalMethod(regionSchedulerClass, "cancelTasks", Plugin.class);

        final Class<?> asyncSchedulerClass = loadClass(SCHEDULER_PACKAGE + "AsyncScheduler");
        asyncRunNow = requireMethod(asyncSchedulerClass, "runNow", Plugin.class, Consumer.class);
        asyncRunDelayed = requireMethod(asyncSchedulerClass, "runDelayed", Plugin.class, Consumer.class, long.class,
                TimeUnit.class);
        asyncRunAtFixedRate = requireMethod(asyncSchedulerClass, "runAtFixedRate", Plugin.class, Consumer.class,
                long.class, long.class, TimeUnit.class);
        asyncCancelTasks = requireMethod(asyncSchedulerClass, "cancelTasks", Plugin.class);

        entityGetScheduler = requireMethod(Entity.class, "getScheduler");
        final Class<?> entitySchedulerClass = loadClass(SCHEDULER_PACKAGE + "EntityScheduler");
        entityRun = requireMethod(entitySchedulerClass, "run", Plugin.class, Consumer.class, Runnable.class);
        entityRunDelayed = requireMethod(entitySchedulerClass, "runDelayed", Plugin.class, Consumer.class,
                Runnable.class, long.class);
        entityRunAtFixedRate = requireMethod(entitySchedulerClass, "runAtFixedRate", Plugin.class, Consumer.class,
                Runnable.class, long.class, long.class);
        taskCancel = requireMethod(loadClass(SCHEDULER_PACKAGE + "ScheduledTask"), "cancel");

        entityTeleportAsync = requireMethod(Entity.class, "teleportAsync", Location.class);
        entityTeleportAsyncWithCause = requireMethod(Entity.class, "teleportAsync", Location.class,
                TeleportCause.class);
        serverOwnedByEntity = requireMethod(Server.class, "isOwnedByCurrentRegion", Entity.class);
        serverOwnedByLocation = requireMethod(Server.class, "isOwnedByCurrentRegion", Location.class);
    }

    /**
     * Checks whether the server is running Folia.
     *
     * @param server the server to inspect
     * @return true when Folia is present and exposes the region schedulers
     */
    public static boolean isFolia(final Server server) {
        if (server == null) {
            return false;
        }
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            Server.class.getMethod("getGlobalRegionScheduler");
            Server.class.getMethod("getRegionScheduler");
            return true;
        } catch (final ClassNotFoundException exception) {
            return false;
        } catch (final NoSuchMethodException exception) {
            return false;
        }
    }

    private static Class<?> loadClass(final String name) {
        try {
            return Class.forName(name);
        } catch (final ClassNotFoundException exception) {
            throw new IllegalStateException("Missing required class " + name, exception);
        }
    }

    private static Method requireMethod(final Class<?> type, final String name, final Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (final NoSuchMethodException exception) {
            throw new IllegalStateException("Missing required method '" + name + "' on " + type.getName(), exception);
        }
    }

    private static Method optionalMethod(final Class<?> type, final String name, final Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (final NoSuchMethodException exception) {
            return null;
        }
    }

    private static Object getScheduler(final Server target, final String name) {
        return invoke(requireMethod(Server.class, name), target);
    }

    private static Object invoke(final Method method, final Object target, final Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (final InvocationTargetException exception) {
            final Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException("Failed to invoke " + method.getName(), cause);
        } catch (final IllegalAccessException exception) {
            throw new IllegalStateException("Failed to access " + method.getName(), exception);
        }
    }

    private static Consumer<Object> consumer(final Runnable task) {
        return ignored -> task.run();
    }

    private static <T> void complete(final CompletableFuture<T> future, final Callable<T> task) {
        try {
            future.complete(task.call());
        } catch (final Throwable throwable) {
            future.completeExceptionally(throwable);
        }
    }

    private static <T> CompletableFuture<T> failedFuture(final Throwable throwable) {
        final CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(throwable);
        return future;
    }

    private ScheduledTaskHandle handle(final Object scheduledTask) {
        if (scheduledTask == null) {
            return ScheduledTaskHandle.noop();
        }
        return () -> invoke(taskCancel, scheduledTask);
    }

    private Object entityScheduler(final Entity entity) {
        return invoke(entityGetScheduler, entity);
    }

    @Override
    public ScheduledTaskHandle runTask(final Runnable task) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(globalRun, globalRegionScheduler, plugin, consumer(task)));
    }

    @Override
    public ScheduledTaskHandle runTaskLater(final Runnable task, final long delayTicks) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(globalRunDelayed, globalRegionScheduler, plugin, consumer(task),
                Math.max(1L, delayTicks)));
    }

    @Override
    public ScheduledTaskHandle runTaskTimer(final Runnable task, final long delayTicks, final long periodTicks) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(globalRunAtFixedRate, globalRegionScheduler, plugin, consumer(task),
                Math.max(1L, delayTicks), Math.max(1L, periodTicks)));
    }

    @Override
    public ScheduledTaskHandle runTaskAsync(final Runnable task) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(asyncRunNow, asyncScheduler, plugin, consumer(task)));
    }

    @Override
    public ScheduledTaskHandle runTaskLaterAsync(final Runnable task, final long delayTicks) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(asyncRunDelayed, asyncScheduler, plugin, consumer(task),
                Math.max(1L, delayTicks * MILLIS_PER_TICK), TimeUnit.MILLISECONDS));
    }

    @Override
    public ScheduledTaskHandle runTaskTimerAsync(final Runnable task, final long delayTicks, final long periodTicks) {
        if (task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(asyncRunAtFixedRate, asyncScheduler, plugin, consumer(task),
                Math.max(1L, delayTicks * MILLIS_PER_TICK), Math.max(MILLIS_PER_TICK, periodTicks * MILLIS_PER_TICK),
                TimeUnit.MILLISECONDS));
    }

    @Override
    public ScheduledTaskHandle runTaskForEntity(final Entity entity, final Runnable task) {
        if (entity == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        final Object scheduler = entityScheduler(entity);
        if (scheduler == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(entityRun, scheduler, plugin, consumer(task), retiredTask(null)));
    }

    @Override
    public ScheduledTaskHandle runTaskForEntity(final Entity entity, final Runnable task, final Runnable retired,
            final long delayTicks) {
        if (entity == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        final Object scheduler = entityScheduler(entity);
        if (scheduler == null) {
            retire(retired);
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(entityRunDelayed, scheduler, plugin, consumer(task), retiredTask(retired),
                Math.max(1L, delayTicks)));
    }

    @Override
    public ScheduledTaskHandle runTaskTimerForEntity(final Entity entity, final Runnable task, final Runnable retired,
            final long delayTicks, final long periodTicks) {
        if (entity == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        final Object scheduler = entityScheduler(entity);
        if (scheduler == null) {
            retire(retired);
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(entityRunAtFixedRate, scheduler, plugin, consumer(task), retiredTask(retired),
                Math.max(1L, delayTicks), Math.max(1L, periodTicks)));
    }

    private static Runnable retiredTask(final Runnable retired) {
        return retired == null ? () -> {
        } : retired;
    }

    private static void retire(final Runnable retired) {
        if (retired != null) {
            retired.run();
        }
    }

    @Override
    public ScheduledTaskHandle runTaskForLocation(final Location location, final Runnable task) {
        if (location == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        final World world = location.getWorld();
        if (world == null) {
            return handle(invoke(regionExecuteLocation, regionScheduler, plugin, location, task));
        }
        return handle(invoke(regionExecuteChunk, regionScheduler, plugin, world,
                Math.floorDiv(location.getBlockX(), 16), Math.floorDiv(location.getBlockZ(), 16), task));
    }

    @Override
    public ScheduledTaskHandle runTaskForRegion(final World world, final int chunkX, final int chunkZ,
            final Runnable task) {
        if (world == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(regionExecuteChunk, regionScheduler, plugin, world, chunkX, chunkZ, task));
    }

    @Override
    public ScheduledTaskHandle runTaskLaterForLocation(final Location location, final Runnable task,
            final long delayTicks) {
        if (location == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(regionRunDelayed, regionScheduler, plugin, location, consumer(task),
                Math.max(1L, delayTicks)));
    }

    @Override
    public ScheduledTaskHandle runTaskTimerForLocation(final Location location, final Runnable task,
            final long delayTicks, final long periodTicks) {
        if (location == null || task == null) {
            return ScheduledTaskHandle.noop();
        }
        return handle(invoke(regionRunAtFixedRate, regionScheduler, plugin, location, consumer(task),
                Math.max(1L, delayTicks), Math.max(1L, periodTicks)));
    }

    @Override
    public <T> CompletableFuture<T> callSync(final Callable<T> task) {
        if (task == null) {
            return CompletableFuture.completedFuture(null);
        }
        final CompletableFuture<T> future = new CompletableFuture<>();
        if (isPrimaryThread()) {
            complete(future, task);
        } else {
            runTask(() -> complete(future, task));
        }
        return future;
    }

    @Override
    public <T> CompletableFuture<T> callSyncForEntity(final Entity entity, final Callable<T> task) {
        if (entity == null) {
            return callSync(task);
        }
        if (task == null) {
            return CompletableFuture.completedFuture(null);
        }
        final CompletableFuture<T> future = new CompletableFuture<>();
        if (isOwnedByCurrentRegion(entity)) {
            complete(future, task);
        } else {
            Object scheduler = entityScheduler(entity);
            Runnable retired = () -> future.complete(null);
            if (scheduler == null || invoke(entityRun, scheduler, plugin,
                    consumer(() -> complete(future, task)), retiredTask(retired)) == null) {
                retired.run();
            }
        }
        return future;
    }

    @Override
    public CompletableFuture<Boolean> teleportAsync(final Entity entity, final Location location) {
        return teleportAsync(entity, location, null);
    }

    @Override
    public CompletableFuture<Boolean> teleportAsync(final Entity entity, final Location location,
            final TeleportCause cause) {
        if (entity == null || location == null) {
            return CompletableFuture.completedFuture(false);
        }
        try {
            final Object result;
            if (cause == null) {
                result = invoke(entityTeleportAsync, entity, location);
            } else {
                result = invoke(entityTeleportAsyncWithCause, entity, location, cause);
            }
            if (result instanceof CompletableFuture<?>) {
                final CompletableFuture<?> future = (CompletableFuture<?>) result;
                return future.thenApply(Boolean.TRUE::equals);
            }
            return CompletableFuture.completedFuture(false);
        } catch (final Throwable throwable) {
            return failedFuture(throwable);
        }
    }

    @Override
    public boolean isFolia() {
        return true;
    }

    @Override
    public boolean isPrimaryThread() {
        return server.isPrimaryThread();
    }

    @Override
    public boolean isOwnedByCurrentRegion(final Entity entity) {
        return entity != null && Boolean.TRUE.equals(invoke(serverOwnedByEntity, server, entity));
    }

    @Override
    public boolean isOwnedByCurrentRegion(final Location location) {
        return location != null && Boolean.TRUE.equals(invoke(serverOwnedByLocation, server, location));
    }

    @Override
    public void cancelTasks() {
        invoke(globalCancelTasks, globalRegionScheduler, plugin);
        if (regionCancelTasks != null) {
            invoke(regionCancelTasks, regionScheduler, plugin);
        }
        invoke(asyncCancelTasks, asyncScheduler, plugin);
    }
}
