package com.arkflame.mineclans.tasks;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.daos.sql.PlaytimeDAO;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.DurationFormat;

/**
 * Counts online time per player for member playtime (playtime.yml). Sessions are timestamps
 * kept in memory: nothing happens per tick. Accumulated time is written to the database on a
 * timer (flush-minutes) and when the player quits, on the database executor. The timer and the
 * writes never touch Bukkit state, so this is safe on Folia.
 *
 * <p>The amounts themselves live in {@link PlaytimeLedger}. Database reads (preload) and writes share
 * {@link #dbLock}, so a preload that reads the total always sees every write that finished before it,
 * and the cached total is never short of a flush that raced it.
 */
public final class PlaytimeTracker implements Listener {
    private static final long TICKS_PER_MINUTE = 20L * 60L;

    private final MineClans plugin;
    /** Session start per online player, in epoch milliseconds. */
    private final Map<UUID, Long> sessionStart = new ConcurrentHashMap<>();
    private final PlaytimeLedger ledger = new PlaytimeLedger();
    /** Orders each database read of a total with each write: a read never interleaves with a write. */
    private final Object dbLock = new Object();
    private ScheduledTaskHandle handle;

    public PlaytimeTracker(MineClans plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled("playtime");
    }

    public void register() {
        if (!enabled() || MineClans.scheduler() == null) {
            return;
        }
        long minutes = Math.max(1L, plugin.getConfigService().getLong("playtime", "flush-minutes", 5L));
        long ticks = minutes * TICKS_PER_MINUTE;
        handle = MineClans.scheduler().runTaskTimerAsync(() -> flush(System.currentTimeMillis(), false), ticks, ticks);
    }

    /** Stops the timer. Call {@link #flushAll()} afterwards to keep the open sessions. */
    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!enabled()) {
            return;
        }
        UUID id = event.getPlayer().getUniqueId();
        sessionStart.put(id, System.currentTimeMillis());
        preload(id);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (!sessionStart.containsKey(id)) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (this) {
            credit(id, now);
            sessionStart.remove(id);
        }
        writePending(id, false);
        // Time handed to the write is in flight and keeps the entry until it completes; anything else is dropped now.
        ledger.forgetOffline(id);
    }

    /** Writes every open session and pending total; used on plugin disable. */
    public void flushAll() {
        flush(System.currentTimeMillis(), true);
    }

    /** Seconds a player has accumulated but that are not yet written, including the open session. */
    public long unflushedSeconds(UUID playerId, long now) {
        Long start = sessionStart.get(playerId);
        long open = start == null ? 0L : DurationFormat.wholeSeconds(Math.max(0L, now - start));
        return ledger.unwrittenSeconds(playerId) + open;
    }

    /**
     * The total for placeholders: the persisted total plus unwritten time. Returns null while the
     * persisted total is still loading (and starts the load).
     */
    public Long cachedTotal(UUID playerId) {
        Long start = sessionStart.get(playerId);
        long open = start == null ? 0L : DurationFormat.wholeSeconds(Math.max(0L, System.currentTimeMillis() - start));
        Long total = ledger.total(playerId, open);
        if (total == null) {
            preload(playerId);
        }
        return total;
    }

    /** Loads a player's persisted total into the cache on the database executor. */
    public void preload(UUID playerId) {
        if (ledger.isLoaded(playerId) || plugin.getDatabaseExecutor() == null) {
            return;
        }
        plugin.getDatabaseExecutor().supply(() -> {
            synchronized (dbLock) {
                ledger.loaded(playerId, dao().seconds(playerId));
            }
            return null;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not load playtime", error);
            return null;
        });
    }

    /** Reads a player's persisted total on the database executor (for /f playtime). */
    public CompletableFuture<Long> persistedSeconds(UUID playerId) {
        return plugin.getDatabaseExecutor().supply(() -> {
            synchronized (dbLock) {
                return dao().seconds(playerId);
            }
        });
    }

    private void flush(long now, boolean synchronous) {
        synchronized (this) {
            for (UUID id : sessionStart.keySet()) {
                credit(id, now);
            }
        }
        for (UUID id : ledger.pendingPlayers()) {
            writePending(id, synchronous);
        }
    }

    /** Moves the open session's elapsed time into pending. Callers hold the tracker monitor. */
    private void credit(UUID id, long now) {
        Long start = sessionStart.get(id);
        if (start == null) {
            return;
        }
        ledger.credit(id, Math.max(0L, now - start));
        sessionStart.put(id, now);
    }

    /** Takes the whole seconds out of pending and writes them; the remainder stays pending. */
    private void writePending(UUID id, boolean synchronous) {
        long seconds;
        synchronized (this) {
            seconds = ledger.takeWholeSeconds(id);
        }
        if (seconds <= 0L) {
            return;
        }
        Runnable write = () -> {
            try {
                synchronized (dbLock) {
                    dao().add(id, seconds);
                    ledger.completeWrite(id, seconds, sessionStart.containsKey(id));
                }
            } catch (RuntimeException error) {
                ledger.restore(id, seconds);
                plugin.getLogger().log(Level.WARNING, "MineClans could not save playtime", error);
            }
        };
        if (synchronous) {
            write.run();
        } else {
            plugin.getDatabaseExecutor().run(write::run);
        }
    }

    private PlaytimeDAO dao() {
        return plugin.getDatabaseProvider().getPlaytimeDAO();
    }
}
