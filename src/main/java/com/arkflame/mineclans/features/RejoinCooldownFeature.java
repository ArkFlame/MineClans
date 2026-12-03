package com.arkflame.mineclans.features;

import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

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
        try {
            dao().setFeature(faction.getId(), REJOIN, playerId.toString(),
                    String.valueOf(expiresAt(now, minutes)));
        } catch (RuntimeException error) {
            MineClans.getInstance().getLogger().log(Level.WARNING, "MineClans could not store the rejoin cooldown",
                    error);
        }
    }

    /** True when {@code playerId} left {@code faction} recently enough that the cooldown still applies. */
    public static boolean isCoolingDown(Faction faction, UUID playerId, long now) {
        if (faction == null || playerId == null || !enabled()) {
            return false;
        }
        String stored = dao().getFeatures(faction.getId(), REJOIN).get(playerId.toString());
        return stored != null && isBlocked(parseExpiry(stored), now);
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
        OfflinePlayer target = Bukkit.getOfflinePlayer(name);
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
                    if (sender instanceof Player) {
                        // Folia: a player may only be messaged from the region that owns it.
                        MineClans.runForEntity((Player) sender, send);
                    } else {
                        runOnPrimary(send);
                    }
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
