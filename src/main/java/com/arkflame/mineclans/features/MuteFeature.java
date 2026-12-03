package com.arkflame.mineclans.features;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;

/**
 * Clan mutes: {@code /f mute <player> <minutes>} silences a member in clan and alliance
 * chat for a while, and {@code /f unmute <player>} lifts it early. A mute only applies
 * while the muted player is still in the clan that set it.
 *
 * <p>Mutes are stored in the faction feature table. Chat runs on the async chat event, so
 * it reads a small in-memory cache filled when the player joins and updated by the
 * commands; the database is never read from the chat thread.
 */
public final class MuteFeature extends FeatureCommand implements Listener {
    public static final String PERMISSION = "mineclans.mute";
    static final String MUTES = "mutes";
    private static final String FEATURE = "mute";
    private static final int DEFAULT_MAX_MINUTES = 1440;
    static final Map<UUID, Mute> ACTIVE = new ConcurrentHashMap<>();
    /** Live session token per online player; guards {@link #cacheIfCurrent} against a quit that raced a load. */
    private static final Map<UUID, Object> SESSIONS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Object SESSION_LOCK = new Object();

    public MuteFeature(MineClans plugin) {
        super(plugin, FEATURE, FEATURE);
    }

    public static MuteFeature get() {
        return new MuteFeature(MineClans.getInstance());
    }

    @Override
    public void execute(Player player, String[] args) {
        handle(player, "mute", args);
    }

    public static void handle(Player player, String action, String[] args) {
        MuteFeature feature = get();
        if (!feature.enabled()) {
            feature.disabled(player);
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            feature.send(player, "no-permission");
            return;
        }
        if ("unmute".equalsIgnoreCase(action)) {
            feature.unmute(player, args);
        } else {
            feature.mute(player, args);
        }
    }

    /** True when the player is muted in the clan with {@code factionId} at time {@code now}. */
    public static boolean isMuted(UUID playerId, UUID factionId, long now) {
        if (playerId == null || factionId == null) {
            return false;
        }
        Mute mute = ACTIVE.get(playerId);
        if (mute == null) {
            return false;
        }
        if (mute.factionId.equals(factionId) && isActive(mute.expiresAt, now)) {
            return true;
        }
        ACTIVE.remove(playerId, mute);
        return false;
    }

    /** Tells a muted player why their clan message was dropped. Chat-thread safe: the send is routed to the entity. */
    public static void notifyMuted(Player player) {
        MineClans.runForEntity(player, () -> get().send(player, "mute.muted"));
    }

    private void mute(Player player, String[] args) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 2) {
            send(player, "mute.usage");
            return;
        }
        int max = maxMinutes();
        int minutes = parseMinutes(args[1], max);
        if (minutes < 0) {
            send(player, "mute.invalid-duration", "%max%", String.valueOf(max));
            return;
        }
        // Name resolution can wait on a profile lookup, so it runs on the database executor first.
        MineClans.runDatabaseThenForEntity(player, () -> resolve(args[0]), targetId -> {
            if (targetId == null) {
                send(player, "mute.player-missing", "%player%", args[0]);
                return;
            }
            if (targetId.equals(player.getUniqueId()) || targetId.equals(own.getOwner())) {
                send(player, "mute.self");
                return;
            }
            if (!own.getMembers().contains(targetId)) {
                send(player, "mute.not-member", "%player%", args[0]);
                return;
            }
            Rank actorRank = member(player).getRank();
            Rank targetRank = own.getRank(targetId);
            if (targetRank != null && actorRank != null && targetRank.isEqualOrHigherThan(actorRank)) {
                send(player, "mute.superior");
                return;
            }
            long expiresAt = expiresAt(System.currentTimeMillis(), minutes);
            UUID factionId = own.getId();
            guardedWrite(player, factionId, () -> {
                dao().setFeature(factionId, MUTES, targetId.toString(), String.valueOf(expiresAt));
                return true;
            }, ignored -> {
                ACTIVE.put(targetId, new Mute(factionId, expiresAt));
                AuditLogFeature.record(own, player.getName(), "mute", args[0] + " for " + minutes + " min");
                send(player, "mute.done", "%player%", args[0], "%minutes%", String.valueOf(minutes));
            });
        });
    }

    /**
     * Lifts any mute a kicked member carried in {@code faction}, so a rejoin does not inherit it.
     * The database write runs on the database executor, so the caller may be on any thread.
     */
    public static void clearOnKick(Faction faction, UUID playerId) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || faction == null || playerId == null) {
            return;
        }
        UUID factionId = faction.getId();
        forgetCached(playerId, factionId);
        plugin.getDatabaseExecutor().run(() -> {
            plugin.getDatabaseProvider().getFactionDAO().setFeature(factionId, MUTES, playerId.toString(), null);
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not clear a mute on kick", error);
            return null;
        });
    }

    private void unmute(Player player, String[] args) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 1) {
            send(player, "mute.unmute-usage");
            return;
        }
        MineClans.runDatabaseThenForEntity(player, () -> resolve(args[0]), targetId -> {
            if (targetId == null) {
                send(player, "mute.player-missing", "%player%", args[0]);
                return;
            }
            UUID factionId = own.getId();
            guardedWrite(player, factionId, () -> {
                dao().setFeature(factionId, MUTES, targetId.toString(), null);
                return true;
            }, ignored -> {
                forgetCached(targetId, factionId);
                AuditLogFeature.record(own, player.getName(), "unmute", args[0]);
                send(player, "mute.undone", "%player%", args[0]);
            });
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!enabled()) {
            return;
        }
        UUID playerId = event.getPlayer().getUniqueId();
        Object session = beginSession(playerId);
        plugin.getFactionPlayerManager().preloadAsync(playerId)
                .thenAccept(member -> {
                    Faction own = member == null ? null : member.getFactionIfCached();
                    if (own == null) {
                        return;
                    }
                    UUID factionId = own.getId();
                    plugin.getDatabaseExecutor().supply(() -> dao().getFeatures(factionId, MUTES).get(playerId.toString()))
                            .thenAccept(value -> {
                                long expiresAt = value == null ? 0L : parseExpiry(value);
                                if (expiresAt > 0) {
                                    cacheIfCurrent(playerId, session, new Mute(factionId, expiresAt));
                                }
                            });
                }).exceptionally(error -> null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        endSession(event.getPlayer().getUniqueId());
    }

    /**
     * Starts an online session for {@code playerId} and returns its token. The asynchronous mute load
     * from the join only caches a mute while its token is still the current one.
     */
    static Object beginSession(UUID playerId) {
        synchronized (SESSION_LOCK) {
            Object token = new Object();
            SESSIONS.put(playerId, token);
            return token;
        }
    }

    /** Ends the session on quit: no load started for it may cache a mute from now on, and the cache is cleared. */
    static void endSession(UUID playerId) {
        synchronized (SESSION_LOCK) {
            SESSIONS.remove(playerId);
            ACTIVE.remove(playerId);
        }
    }

    /** Caches {@code mute} only if {@code session} is still the player's live session. */
    static boolean cacheIfCurrent(UUID playerId, Object session, Mute mute) {
        synchronized (SESSION_LOCK) {
            if (session == null || SESSIONS.get(playerId) != session) {
                return false;
            }
            ACTIVE.put(playerId, mute);
            return true;
        }
    }

    /**
     * Drops the cached mute of {@code playerId} only when it belongs to {@code factionId}. A mute the player
     * carries in another clan stays in force; lifting it here would diverge from that clan's stored row.
     */
    static void forgetCached(UUID playerId, UUID factionId) {
        Mute cached = ACTIVE.get(playerId);
        if (cached != null && cached.factionId.equals(factionId)) {
            ACTIVE.remove(playerId, cached);
        }
    }

    static int parseMinutes(String text, int max) {
        try {
            int minutes = Integer.parseInt(text.trim());
            return minutes >= 1 && minutes <= max ? minutes : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    static long expiresAt(long now, int minutes) {
        return now + minutes * 60_000L;
    }

    static boolean isActive(long expiresAt, long now) {
        return now < expiresAt;
    }

    private int maxMinutes() {
        Object configured = plugin.getConfigService().get(FEATURE, "max-minutes");
        return configured instanceof Number ? Math.max(1, ((Number) configured).intValue()) : DEFAULT_MAX_MINUTES;
    }

    static long parseExpiry(String stored) {
        try {
            return Long.parseLong(stored.trim());
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    private static UUID resolve(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(name);
        return target == null ? null : target.getUniqueId();
    }

    /** Immutable cache entry: the clan the mute belongs to and when it ends. */
    static final class Mute {
        final UUID factionId;
        final long expiresAt;

        Mute(UUID factionId, long expiresAt) {
            this.factionId = factionId;
            this.expiresAt = expiresAt;
        }
    }
}
