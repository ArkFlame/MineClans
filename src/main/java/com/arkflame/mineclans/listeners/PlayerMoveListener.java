package com.arkflame.mineclans.listeners;

import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.tasks.TeleportScheduler;
import com.arkflame.mineclans.utils.Titles;

public class PlayerMoveListener implements Listener {
    /** A clan hologram is anchored to the old world, so drop it when the player changes world. */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin != null && plugin.getHolograms() != null) {
            plugin.getHolograms().hide(event.getPlayer());
        }
    }

    /** A quitting player's hologram and throttle entry are dropped so nothing outlives the session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin != null && plugin.getHolograms() != null) {
            plugin.getHolograms().forget(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (event.getTo() == null) {
            return;
        }
        TeleportScheduler teleportScheduler = MineClans.getInstance().getTeleportScheduler();

        // Check if player is teleporting
        if (teleportScheduler.isTeleporting(player)) {
            // Ignore if only the player's head rotated (yaw/pitch change)
            if (event.getFrom().getWorld() == event.getTo().getWorld() &&
                    event.getFrom().getX() == event.getTo().getX() &&
                    event.getFrom().getY() == event.getTo().getY() &&
                    event.getFrom().getZ() == event.getTo().getZ()) {
                return; // No actual movement, only head rotation
            }

            // Get the original teleport start location
            Location startLocation = teleportScheduler.getStartLocation(player);
            if (startLocation != null) {
                // Check if the player moved more than 1 block from the starting location
                if (startLocation.getWorld() != event.getTo().getWorld()
                        || startLocation.distanceSquared(event.getTo()) > 1.0) {
                    ConfigWrapper messages = MineClans.getInstance().getMessages(player);
                    teleportScheduler.cancelTeleport(player);
                    ChatColors.sendMessage(player, messages.getText("factions.home.cancelled"));
                }
            }
        }

        int fromX = event.getFrom().getBlockX() >> 4;
        int fromZ = event.getFrom().getBlockZ() >> 4;
        int toX = event.getTo().getBlockX() >> 4;
        int toZ = event.getTo().getBlockZ() >> 4;

        // Player changes chunks
        if (fromX != toX || fromZ != toZ || event.getFrom().getWorld() != event.getTo().getWorld()) {
            // Get plugin instance once to avoid repeated calls
            MineClans plugin = MineClans.getInstance();

            // Get chunk coordinates
            String worldName = event.getTo().getWorld().getName();
            if (plugin.getBorders() != null) {
                plugin.getBorders().onChunkChange(player, toX, toZ, worldName);
            }

            // Get chunk claim data
            ChunkCoordinate fromChunk = plugin.getClaimedChunks().getChunkAt(fromX, fromZ, event.getFrom().getWorld().getName());
            ChunkCoordinate toChunk = plugin.getClaimedChunks().getChunkAt(toX, toZ, worldName);

            // Get faction IDs (may be null if chunk is not claimed)
            UUID fromFactionId = fromChunk != null ? fromChunk.getFactionId() : null;
            UUID toFactionId = toChunk != null ? toChunk.getFactionId() : null;

            // Handle leaving message - only if we're actually leaving a faction's territory
            // to wilderness
            // or to a different faction's territory
            if (fromChunk != null
                    && (toChunk == null || (fromFactionId == null || !fromFactionId.equals(toFactionId)))) {
                if (toFactionId == null) {
                    Faction fromFaction = plugin.getFactionManager().getFactionIfCached(fromFactionId);
                    if (fromFaction == null) {
                        plugin.getFactionManager().preloadFactionAsync(fromFactionId);
                    }
                    String fromFactionName = fromFaction != null ? fromFaction.getName() : "Unknown";
                    boolean isSameTeam = MineClans.getInstance().getAPI().isSameTeamCached(player, fromFactionId);
                    String leftMessage = isSameTeam ? "factions.claims.left.message-team"
                            : "factions.claims.left.message-enemy";

                    Titles.sendActionBar(player, plugin.getMessages(player).getText(leftMessage,
                            "%x%", String.valueOf(fromX),
                            "%z%", String.valueOf(fromZ),
                            "%owner%", fromFactionName));
                }
                // Leaving a claim removes that player's temporary hologram.
                if (plugin.getHolograms() != null) {
                    plugin.getHolograms().hide(player);
                }
            }

            // Handle entering message - only if we're entering a faction's territory from
            // wilderness
            // or from a different faction's territory
            if (toChunk != null
                    && (fromChunk == null || (toFactionId != null && !toFactionId.equals(fromFactionId)))) {
                Faction toFaction = plugin.getFactionManager().getFactionIfCached(toFactionId);
                boolean showHologram = toFactionId != null && plugin.getHolograms() != null
                        && plugin.getHolograms().showsOnClaimEnter();
                if (toFaction == null && !showHologram) {
                    plugin.getFactionManager().preloadFactionAsync(toFactionId);
                }
                String toFactionName = toFaction != null ? toFaction.getName() : "Unknown";
                boolean isSameTeam = MineClans.getInstance().getAPI().isSameTeamCached(player, toFactionId);
                String enteredMessage = isSameTeam ? "factions.claims.entered.message-team"
                        : "factions.claims.entered.message-enemy";

                Titles.sendActionBar(player, plugin.getMessages(player).getText(enteredMessage,
                        "%x%", String.valueOf(toX),
                        "%z%", String.valueOf(toZ),
                        "%owner%", toFactionName));
                plugin.getSounds().playClaimEnter(player);
                if (showHologram) {
                    if (toFaction == null) {
                        MineClans.runDatabaseThenForEntity(player, () -> plugin.getFactionManager().getFaction(toFactionId),
                                faction -> showIfInClaim(plugin, player, faction, toFactionId));
                    } else {
                        plugin.getSchedulerProvider().runTaskForEntity(player,
                                () -> showIfInClaim(plugin, player, toFaction, toFactionId));
                    }
                }
            }
        }
    }

    private void showIfInClaim(MineClans plugin, Player player, Faction faction, UUID factionId) {
        if (faction == null || !player.isOnline()) {
            return;
        }
        Location location = player.getLocation();
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(
                location.getBlockX() >> 4, location.getBlockZ() >> 4, location.getWorld().getName());
        if (claim != null && factionId.equals(claim.getFactionId())) {
            plugin.getHolograms().show(player, faction);
        }
    }
}
