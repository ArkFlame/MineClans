package com.arkflame.mineclans.tasks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.api.results.KickResult.KickResultType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Once a day, removes members who have been offline longer than inactive.days.
 * Disabled by inactive.enabled=false or days=0. The clan leader and members who have
 * never logged in are never removed.
 */
public final class InactiveMemberTask implements Runnable {
    static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;
    static final long DAY_TICKS = 24L * 60L * 60L * 20L;
    private static final long FIRST_RUN_TICKS = 20L * 60L * 5L;

    private ScheduledTaskHandle handle;

    /** The instant before which a last login counts as inactive. */
    static long cutoff(long now, int days) {
        return now - (long) days * DAY_MILLIS;
    }

    /** True when the last login is real (after the epoch) and older than the cutoff. */
    static boolean isInactive(long lastPlayed, long cutoff) {
        return lastPlayed > 0L && lastPlayed < cutoff;
    }

    /** Only offline, non-leader members whose last login predates the cutoff are kicked. */
    static boolean kickable(boolean online, boolean leader, long lastPlayed, long cutoff) {
        return !online && !leader && isInactive(lastPlayed, cutoff);
    }

    @Override
    public void run() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getConfigService() == null
                || !plugin.getConfigService().isEnabled("inactive")) {
            return;
        }
        int days = plugin.getConfigService().getInt("inactive", "days", 0);
        if (days <= 0) {
            return;
        }
        long cutoff = cutoff(System.currentTimeMillis(), days);
        plugin.getDatabaseExecutor().run(() -> sweep(plugin, days, cutoff))
                .exceptionally(error -> {
                    plugin.getLogger().log(java.util.logging.Level.WARNING,
                            "MineClans inactive-member sweep failed", error);
                    return null;
                });
    }

    /** Runs on the database executor. Kicks go through the API, which is safe off the main thread. */
    private static void sweep(MineClans plugin, int days, long cutoff) {
        Map<UUID, Collection<UUID>> byFaction = plugin.getDatabaseProvider().getMemberDAO().membersByFaction();
        for (Map.Entry<UUID, Collection<UUID>> row : byFaction.entrySet()) {
            Faction faction = plugin.getFactionManager().getFaction(row.getKey());
            if (faction == null) {
                continue;
            }
            UUID leader = faction.getOwner();
            for (UUID memberId : new ArrayList<>(row.getValue())) {
                // Online members are never kicked, so skip them before any offline lookup (kickable() needs !online).
                if (Bukkit.getPlayer(memberId) != null) {
                    continue;
                }
                OfflinePlayer offline = Bukkit.getOfflinePlayer(memberId);
                if (!kickable(offline.isOnline(), memberId.equals(leader), offline.getLastPlayed(), cutoff)) {
                    continue;
                }
                String name = offline.getName();
                if (name == null) {
                    continue;
                }
                KickResult result = plugin.getAPI().kick(name);
                if (result != null && result.getState() == KickResultType.SUCCESS) {
                    // Localized per recipient: each online member gets the notice in their own language.
                    String playerName = name;
                    String dayCount = Integer.toString(days);
                    MineClans.scheduler().runTask(() -> faction.sendLocalizedMessage("features.inactive.kicked",
                            "%player%", playerName, "%days%", dayCount));
                }
            }
        }
    }

    public void register() {
        if (MineClans.scheduler() == null) {
            return;
        }
        handle = MineClans.scheduler().runTaskTimerAsync(this, FIRST_RUN_TICKS, DAY_TICKS);
    }

    public void cancel() {
        if (handle != null) {
            handle.cancel();
            handle = null;
        }
    }
}
