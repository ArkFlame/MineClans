package com.arkflame.mineclans.listeners;

import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.holograms.ViewerHolograms;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.tasks.TeleportScheduler;
import com.arkflame.mineclans.utils.Titles;

public class PlayerMoveListener implements Listener {
    private final Moves moves;

    public PlayerMoveListener() {
        this(new PluginMoves());
    }

    /** Test seam: teleport state and chunk changes go through {@link Moves}, so no MineClans instance is needed. */
    PlayerMoveListener(Moves moves) {
        this.moves = moves;
    }

    /** A clan hologram is anchored to the old world, so drop it when the player changes world. */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        ViewerHolograms holograms = moves.holograms();
        if (holograms != null) {
            holograms.hide(event.getPlayer());
        }
    }

    /** A quitting player's hologram and throttle entry are dropped so nothing outlives the session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ViewerHolograms holograms = moves.holograms();
        if (holograms != null) {
            holograms.forget(event.getPlayer());
        }
    }

    /** Taking damage while a home, warp or claim warmup is pending cancels it, as moving away does. */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            return;
        }
        Player player = (Player) event.getEntity();
        if (moves.isTeleporting(player) && moves.cancelTeleport(player)) {
            moves.teleportCancelledNotice(player);
        }
    }

    /**
     * Per-move entry point. The common case (same chunk, same world, no pending teleport)
     * returns after a few comparisons; no allocation happens on that path.
     */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        Location from = event.getFrom();
        if (to == null || from == null) {
            return;
        }
        Player player = event.getPlayer();

        if (moves.isTeleporting(player)) {
            // Head rotation alone is not a move; nothing else can change chunks here either.
            if (MovementGeometry.isRotationOnly(from.getWorld() == to.getWorld(),
                    from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ())) {
                return;
            }
            cancelTeleportIfMovedAway(player, to);
        }

        int fromX = MovementGeometry.chunkOf(from.getBlockX());
        int fromZ = MovementGeometry.chunkOf(from.getBlockZ());
        int toX = MovementGeometry.chunkOf(to.getBlockX());
        int toZ = MovementGeometry.chunkOf(to.getBlockZ());
        boolean sameWorld = from.getWorld() == to.getWorld();
        if (!MovementGeometry.changedChunk(sameWorld, from.getBlockX(), from.getBlockZ(),
                to.getBlockX(), to.getBlockZ())) {
            return;
        }
        moves.chunkChanged(player, from, to, fromX, fromZ, toX, toZ);
    }

    /** Cancels a pending teleport once the player has left the one-block radius of its start. */
    private void cancelTeleportIfMovedAway(Player player, Location to) {
        Location startLocation = moves.teleportStart(player);
        if (startLocation == null) {
            return;
        }
        boolean sameWorld = startLocation.getWorld() == to.getWorld();
        // distanceSquared rejects cross-world input, so it is only evaluated when worlds match.
        double distanceSquared = sameWorld ? startLocation.distanceSquared(to) : 0.0;
        if (MovementGeometry.isBeyondCancelRadius(sameWorld, distanceSquared) && moves.cancelTeleport(player)) {
            moves.teleportCancelledNotice(player);
        }
    }

    /** Runs only after a real chunk or world change: border tracking, leave and enter messages. */
    static void handleChunkChange(MineClans plugin, Player player, Location from, Location to,
            int fromX, int fromZ, int toX, int toZ) {
        String worldName = to.getWorld().getName();
        if (plugin.getBorders() != null) {
            plugin.getBorders().onChunkChange(player, toX, toZ, worldName);
        }

        ChunkCoordinate fromChunk = plugin.getClaimedChunks().getChunkAt(fromX, fromZ, from.getWorld().getName());
        ChunkCoordinate toChunk = plugin.getClaimedChunks().getChunkAt(toX, toZ, worldName);
        UUID fromFactionId = fromChunk != null ? fromChunk.getFactionId() : null;
        UUID toFactionId = toChunk != null ? toChunk.getFactionId() : null;

        if (fromChunk != null
                && (toChunk == null || (fromFactionId == null || !fromFactionId.equals(toFactionId)))) {
            announceLeaving(plugin, player, fromX, fromZ, fromFactionId, toFactionId);
        }

        if (toChunk != null
                && (fromChunk == null || (toFactionId != null && !toFactionId.equals(fromFactionId)))) {
            announceEntering(plugin, player, toX, toZ, toFactionId);
        }
    }

    /** Leaving a claim into the wilderness or another faction's land; hides the claim hologram. */
    private static void announceLeaving(MineClans plugin, Player player, int fromX, int fromZ, UUID fromFactionId,
            UUID toFactionId) {
        if (toFactionId == null) {
            Faction fromFaction = plugin.getFactionManager().getFactionIfCached(fromFactionId);
            if (fromFaction == null) {
                plugin.getFactionManager().preloadFactionAsync(fromFactionId);
            }
            String fromFactionName = fromFaction != null ? fromFaction.getName()
                    : plugin.getMessages(player).getText("factions.unknown_clan");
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

    /** Entering a claim from the wilderness or another faction's land; may show the claim hologram. */
    private static void announceEntering(MineClans plugin, Player player, int toX, int toZ, UUID toFactionId) {
        Faction toFaction = plugin.getFactionManager().getFactionIfCached(toFactionId);
        boolean showHologram = toFactionId != null && plugin.getHolograms() != null
                && plugin.getHolograms().showsOnClaimEnter();
        if (toFaction == null && !showHologram) {
            plugin.getFactionManager().preloadFactionAsync(toFactionId);
        }
        String toFactionName = toFaction != null ? toFaction.getName()
                : plugin.getMessages(player).getText("factions.unknown_clan");
        boolean isSameTeam = MineClans.getInstance().getAPI().isSameTeamCached(player, toFactionId);
        String enteredMessage = isSameTeam ? "factions.claims.entered.message-team"
                : "factions.claims.entered.message-enemy";

        Titles.sendActionBar(player, plugin.getMessages(player).getText(enteredMessage,
                "%x%", String.valueOf(toX),
                "%z%", String.valueOf(toZ),
                "%owner%", toFactionName));
        plugin.getSounds().playClaimEnter(player);
        if (plugin.getClaimAlerts() != null) {
            plugin.getClaimAlerts().intrusion(player, toFactionId, isSameTeam, toX, toZ);
        }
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

    private static void showIfInClaim(MineClans plugin, Player player, Faction faction, UUID factionId) {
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

    /** Everything the move listener needs from the running plugin. */
    interface Moves {
        boolean isTeleporting(Player player);

        /** Where the pending teleport started, or null when there is none. */
        Location teleportStart(Player player);

        /** Cancels the pending teleport; true when one was actually cancelled. */
        boolean cancelTeleport(Player player);

        void teleportCancelledNotice(Player player);

        /** Called only on a real chunk or world change, never on the same-chunk fast path. */
        void chunkChanged(Player player, Location from, Location to, int fromX, int fromZ, int toX, int toZ);

        /** The hologram service the quit and world-change handlers drive; null when none is running. */
        default ViewerHolograms holograms() {
            return null;
        }
    }

    /** Production adapter. Every lookup is null-safe, so a move during shutdown does nothing instead of throwing. */
    private static final class PluginMoves implements Moves {
        @Override
        public ViewerHolograms holograms() {
            MineClans plugin = MineClans.getInstance();
            return plugin == null ? null : plugin.getHolograms();
        }

        @Override
        public boolean isTeleporting(Player player) {
            MineClans plugin = MineClans.getInstance();
            return plugin != null && plugin.getTeleportScheduler() != null
                    && plugin.getTeleportScheduler().isTeleporting(player);
        }

        @Override
        public Location teleportStart(Player player) {
            MineClans plugin = MineClans.getInstance();
            if (plugin == null || plugin.getTeleportScheduler() == null) {
                return null;
            }
            return plugin.getTeleportScheduler().getStartLocation(player);
        }

        @Override
        public boolean cancelTeleport(Player player) {
            MineClans plugin = MineClans.getInstance();
            return plugin != null && plugin.getTeleportScheduler() != null
                    && plugin.getTeleportScheduler().cancelTeleport(player);
        }

        @Override
        public void teleportCancelledNotice(Player player) {
            MineClans plugin = MineClans.getInstance();
            if (plugin != null) {
                ChatColors.sendMessage(player, plugin.getMessages(player).getText("factions.home.cancelled"));
            }
        }

        @Override
        public void chunkChanged(Player player, Location from, Location to, int fromX, int fromZ, int toX, int toZ) {
            MineClans plugin = MineClans.getInstance();
            if (plugin != null) {
                handleChunkChange(plugin, player, from, to, fromX, fromZ, toX, toZ);
            }
        }
    }
}
