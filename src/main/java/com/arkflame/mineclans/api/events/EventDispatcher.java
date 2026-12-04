package com.arkflame.mineclans.api.events;

import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

/**
 * Fires MineClans API events on the primary server thread.
 *
 * <p>API methods are commonly invoked from the database executor. Bukkit events
 * must be dispatched from the global/primary thread, so this helper hops there
 * before calling the event bus. Informational (non-cancellable) events are
 * dispatched without blocking so a slow listener cannot stall the database
 * pool; cancellable events block briefly because the caller needs the result.</p>
 */
public final class EventDispatcher {
    private static final long FIRE_TIMEOUT_SECONDS = 5L;

    private EventDispatcher() {
    }

    /**
     * Dispatches an event on the primary thread. Failures are logged and never
     * propagate into the calling API method.
     *
     * @param event the event to dispatch
     * @return the same event, useful for fluent cancellation checks
     */
    public static <T extends Event> T fire(T event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.isEnabled() || event == null) {
            return event;
        }
        try {
            if (event.getHandlers().getRegisteredListeners().length == 0) {
                // Nobody listens: there is nothing to dispatch and nothing to wait for. Skipping the hop to the
                // primary thread keeps commands such as sethome from stalling on a busy global region.
                return event;
            }
            SchedulerProvider scheduler = MineClans.scheduler();
            if (scheduler == null || scheduler.isPrimaryThread()) {
                Bukkit.getPluginManager().callEvent(event);
                return event;
            }
            if (event instanceof Cancellable) {
                // The caller inspects the cancellation flag immediately, so wait
                // for the primary thread to finish dispatching.
                scheduler.callSync(() -> {
                    Bukkit.getPluginManager().callEvent(event);
                    return null;
                }).get(FIRE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } else {
                scheduler.runTask(() -> Bukkit.getPluginManager().callEvent(event));
            }
        } catch (CancellationException ignored) {
            // The plugin is disabling; nothing to dispatch.
        } catch (Exception error) {
            plugin.getLogger().log(Level.WARNING,
                    "Could not dispatch " + event.getClass().getSimpleName(), error);
        }
        return event;
    }

    /**
     * Dispatches a cancellable event and reports whether a listener cancelled it.
     *
     * @param event the cancellable event
     * @return true when the event was cancelled
     */
    public static boolean fireCancellable(Cancellable event) {
        fire((Event) event);
        return event.isCancelled();
    }

    /**
     * Non-blocking {@link #fireCancellable}. Use this from a region or entity thread: the event is dispatched on the
     * primary thread and the future completes with the cancellation flag there. The caller is never blocked.
     */
    public static java.util.concurrent.CompletableFuture<Boolean> fireCancellableAsync(Cancellable event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.isEnabled() || event == null) {
            return java.util.concurrent.CompletableFuture.completedFuture(event != null && event.isCancelled());
        }
        SchedulerProvider scheduler = MineClans.scheduler();
        return cancelledAsync(event, scheduler == null ? () -> true : scheduler::isPrimaryThread,
                task -> scheduler.runTask(task),
                e -> Bukkit.getPluginManager().callEvent(e));
    }

    /**
     * The testable core of {@link #fireCancellableAsync}: the thread check, the hop and the dispatch are injected.
     * On the primary thread the event is dispatched inline. Elsewhere it is handed to {@code hop} and the future
     * completes after dispatch, with the flag that the listeners left behind.
     */
    static java.util.concurrent.CompletableFuture<Boolean> cancelledAsync(Cancellable event,
            java.util.function.BooleanSupplier onPrimary, java.util.function.Consumer<Runnable> hop,
            java.util.function.Consumer<Event> dispatch) {
        java.util.concurrent.CompletableFuture<Boolean> result = new java.util.concurrent.CompletableFuture<>();
        Runnable dispatchAndReport = () -> {
            try {
                dispatch.accept((Event) event);
                result.complete(event.isCancelled());
            } catch (RuntimeException error) {
                result.completeExceptionally(error);
            }
        };
        if (onPrimary.getAsBoolean()) {
            dispatchAndReport.run();
            return result;
        }
        try {
            hop.accept(dispatchAndReport);
        } catch (RuntimeException rejected) {
            result.completeExceptionally(rejected);
        }
        return result;
    }
}
