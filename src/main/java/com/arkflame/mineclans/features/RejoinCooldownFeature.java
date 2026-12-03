package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.services.DisbandTombstones;

/**
 * Rejoin cooldown: a player who leaves or is kicked from a clan cannot join that same
 * clan again until {@code cooldown-minutes} have passed. Other clans are not affected.
 *
 * <p>The cooldown is stored in the faction feature table, keyed by player id, with the
 * expiry time in epoch milliseconds. It has no command of its own; the join path in
 * {@code ClanMemberOps} asks {@link #isCoolingDown} and the kick path calls
 * {@link #markLeft}. Both run where the other membership writes already run, which is
 * the database executor for commands.
 */
public final class RejoinCooldownFeature {
    public static final String FEATURE = "rejoin-cooldown";
    static final String REJOIN = "rejoin";
    private static final int DEFAULT_COOLDOWN_MINUTES = 60;

    private RejoinCooldownFeature() {
    }

    public static boolean enabled() {
        MineClans plugin = MineClans.getInstance();
        return plugin != null && FeatureCommand.enabled(plugin.getConfigService(), FEATURE);
    }

    /** Records that {@code playerId} left or was kicked from {@code faction} at {@code now}. */
    public static void markLeft(Faction faction, UUID playerId, long now) {
        int minutes = cooldownMinutes();
        if (faction == null || playerId == null || !enabled() || minutes <= 0) {
            return;
        }
        // A cooldown row for a clan that is being disbanded would outlive it; skip the write instead.
        DisbandTombstones.WriteTicket ticket = MineClans.getInstance().getDisbandTombstones().begin(faction.getId());
        if (ticket == null) {
            return;
        }
        try {
            dao().setFeature(faction.getId(), REJOIN, playerId.toString(),
                    String.valueOf(expiresAt(now, minutes)));
        } catch (RuntimeException error) {
            MineClans.getInstance().getLogger().log(Level.WARNING, "MineClans could not store the rejoin cooldown",
                    error);
        } finally {
            ticket.close();
        }
    }

    /**
     * True when {@code playerId} left {@code faction} recently enough that the cooldown still applies.
     * Reads only this player's row. An expired row is deleted on the way out, so the table does not
     * keep growing between prune passes. Runs on the database executor.
     */
    public static boolean isCoolingDown(Faction faction, UUID playerId, long now) {
        if (faction == null || playerId == null || !enabled()) {
            return false;
        }
        String key = playerId.toString();
        String stored = dao().getFeatureValue(faction.getId(), REJOIN, key);
        if (stored == null) {
            return false;
        }
        if (isBlocked(parseExpiry(stored), now)) {
            return true;
        }
        dao().setFeature(faction.getId(), REJOIN, key, null);
        return false;
    }

    /**
     * Deletes every rejoin cooldown whose expiry has passed. Runs on the database executor from a periodic
     * timer, never on a join. Returns the number of rows removed.
     */
    public static int pruneExpired(long now) {
        return pruneExpired(dao(), now);
    }

    public static int pruneExpired(FactionDAO dao, long now) {
        List<Object[]> expired = new ArrayList<>();
        dao.loadFeatureValues(REJOIN, (factionId, entry) -> {
            if (isExpired(entry.getValue(), now)) {
                expired.add(new Object[] { factionId, entry.getKey() });
            }
        });
        for (Object[] row : expired) {
            dao.setFeature((UUID) row[0], REJOIN, (String) row[1], null);
        }
        return expired.size();
    }

    /** True when a stored expiry is past (or unreadable, which counts as stale). */
    static boolean isExpired(String stored, long now) {
        return !isBlocked(parseExpiry(stored), now);
    }

    /**
     * {@code /f cooldown clear <player>}: lifts the rejoin cooldown for a player in every clan.
     * The delete runs on the database executor; the reply is sent back on the primary thread.
     */
    public static void handleCooldown(CommandSender sender, String[] args) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return;
        }
        if (args.length != 2 || !"clear".equalsIgnoreCase(args[0])) {
            reply(sender, "cooldown.usage");
            return;
        }
        String name = args[1];
        // Bukkit.getOfflinePlayer(name) can wait on a profile lookup, so it runs on the database executor.
        // The reply comes back on the sender's thread.
        Player senderPlayer = sender instanceof Player ? (Player) sender : null;
        MineClans.runDatabaseThenForEntity(senderPlayer, () -> Bukkit.getOfflinePlayer(name), target -> {
            if (target == null || !(target.hasPlayedBefore() || target.isOnline())) {
                reply(sender, "cooldown.player-missing", "%player%", name);
                return;
            }
            String key = target.getUniqueId().toString();
            plugin.getDatabaseExecutor().supply(() -> dao().clearFeatureKeyEverywhere(REJOIN, key))
                    .whenComplete((cleared, error) -> {
                        if (error != null) {
                            plugin.getLogger().log(Level.WARNING, "MineClans could not clear a rejoin cooldown", error);
                        }
                        String result = error != null ? "cooldown.failed"
                                : Boolean.TRUE.equals(cleared) ? "cooldown.cleared" : "cooldown.none";
                        Runnable send = () -> reply(sender, result, "%player%", name);
                        if (senderPlayer != null) {
                            // Folia: a player may only be messaged from the region that owns it.
                            MineClans.runForEntity(senderPlayer, send);
                        } else {
                            runOnPrimary(send);
                        }
                    });
        });
    }

    private static void reply(CommandSender sender, String key, String... replacements) {
        sender.sendMessage(MineClans.getInstance().getMessages().getText("features." + key, replacements));
    }

    private static void runOnPrimary(Runnable task) {
        SchedulerProvider scheduler = MineClans.scheduler();
        if (scheduler == null) {
            task.run();
        } else {
            scheduler.runTask(task);
        }
    }

    static long expiresAt(long now, int minutes) {
        return now + minutes * 60_000L;
    }

    /** The cooldown applies strictly before the expiry instant. */
    static boolean isBlocked(long expiresAt, long now) {
        return now < expiresAt;
    }

    static long parseExpiry(String stored) {
        try {
            return Long.parseLong(stored.trim());
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    static int cooldownMinutes() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return DEFAULT_COOLDOWN_MINUTES;
        }
        Object configured = plugin.getConfigService().get(FEATURE, "cooldown-minutes");
        return configured instanceof Number ? ((Number) configured).intValue() : DEFAULT_COOLDOWN_MINUTES;
    }

    private static FactionDAO dao() {
        return MineClans.getInstance().getDatabaseProvider().getFactionDAO();
    }
}
