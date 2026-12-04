package com.arkflame.mineclans.tasks;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.LocationData;

import java.util.UUID;

public final class TeleportScheduler {

    private final TeleportWarmups<TeleportTask> teleportMap = new TeleportWarmups<>();

    private ScheduledTaskHandle task;

    public TeleportScheduler() {
        startTask();
    }

    /**
     * Schedule a teleport for a player.
     * Replaces any existing scheduled teleport for that player.
     *
     * @param player         the player to teleport
     * @param locationData   the target location
     * @param delayInSeconds the delay before teleporting
     */
    public void schedule(Player player, LocationData locationData, int delayInSeconds) {
        if (locationData == null)
            return;
        scheduleAction(player, delayInSeconds, () -> {
            locationData.teleport(player);
            player.sendMessage(MineClans.getInstance().getMessages(player).getText("factions.teleport.success"));
        });
    }

    public void scheduleAction(Player player, int delayInSeconds, Runnable action) {
        if (player == null)
            return;
        MineClans.runForEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            UUID playerId = player.getUniqueId();
            long scheduledTime = System.currentTimeMillis() + (delayInSeconds * 1000L);
            Location startLocation = player.getLocation();

            // Replaces any older warmup for this player: the old action never runs
            teleportMap.schedule(playerId, new TeleportTask(player, action, scheduledTime, startLocation));
        });
    }

    /**
     * Check if a player is currently scheduled for teleport.
     *
     * @param player the player to check
     * @return true if the player has a scheduled teleport, false otherwise
     */
    public boolean isTeleporting(Player player) {
        return player != null && teleportMap.contains(player.getUniqueId());
    }

    /**
     * Get the starting location of a player's teleport.
     *
     * @param player the player to check
     * @return the starting location or null if not found
     */
    public Location getStartLocation(Player player) {
        if (player == null) {
            return null;
        }
        TeleportTask task = teleportMap.get(player.getUniqueId());
        return task != null ? task.getStartLocation() : null;
    }

    /**
     * Cancel a scheduled teleport for a player.
     *
     * @param player the player whose teleport should be cancelled
     * @return true if a teleport was cancelled, false if none existed
     */
    public boolean cancelTeleport(Player player) {
        if (player == null)
            return false;
        return teleportMap.cancel(player.getUniqueId()) != null;
    }

    public void stopTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /**
     * Stops the repeating task. Kept as an alias for shutdown paths.
     */
    public void stop() {
        stopTask();
        teleportMap.clear();
    }

    // Start the repeating task to check and process scheduled teleports
    private void startTask() {
        stopTask();
        if (MineClans.scheduler() == null) {
            return;
        }
        task = MineClans.scheduler().runTaskTimerAsync(() -> {
            long currentTime = System.currentTimeMillis();
            for (TeleportTask waiting : teleportMap.waiting(currentTime)) {
                Player player = waiting.getPlayer();
                if (player != null && player.isOnline() && MineClans.getInstance().getSounds() != null) {
                    MineClans.runForEntity(player,
                            () -> MineClans.getInstance().getSounds().playTeleportCountdown(player));
                }
            }
            // takeDue removes each due warmup once, so the performer below runs it exactly once.
            for (TeleportTask due : teleportMap.takeDue(currentTime)) {
                Player player = due.getPlayer();
                MineClans.runForEntity(player, due::perform);
            }
        }, 20L, 20L); // Runs every second (20 ticks)
    }

    // Inner class to hold teleport data
    private static class TeleportTask implements TeleportWarmups.Timed {
        private final Player player;
        private final Runnable action;
        private final long scheduledTime;
        private final Location startLocation;

        public TeleportTask(Player player, Runnable action, long scheduledTime, Location startLocation) {
            this.player = player;
            this.action = action;
            this.scheduledTime = scheduledTime;
            this.startLocation = startLocation;
        }

        public Player getPlayer() {
            return player;
        }

        @Override
        public long dueAt() {
            return scheduledTime;
        }

        public Location getStartLocation() {
            return startLocation;
        }

        public void perform() {
            if (player != null && player.isOnline()) {
                action.run();
            }
        }
    }
}
