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
}
