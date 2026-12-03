package com.arkflame.mineclans.tasks;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.claims.ClaimBorderGeometry;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.particle.ParticleUtil;

/**
 * Draws claim borders for map viewers. The timer runs every {@link #CHECK_PERIOD_TICKS}
 * ticks on the global thread. Each viewer is handled on its own region thread through
 * {@link MineClans#runForEntity}, which is the only place that reads the player's location.
 * A viewer's borders are redrawn only when the viewer changed chunk or when
 * {@code claims.particle-refresh-ticks} has passed since the last draw.
 */
public class ClaimedChunksParticleTask {
    /** Timer period. A chunk change is noticed within this many ticks. */
    public static final long CHECK_PERIOD_TICKS = 10L;

    /** Y layers per border sample: the player's Y + 1 through + 3, as before. */
    private static final int Y_LAYERS = 3;
    /** Offset of the lowest layer from the player's Y + 1. */
    private static final int LOWEST_LAYER_OFFSET = -1;
    /** Runs between sweeps that drop state for players who went offline (about 10 s). */
    private static final int SWEEP_EVERY_RUNS = 60;

    private static final String[] SAME_FACTION_PARTICLE = { "VILLAGER_HAPPY", "HAPPY_VILLAGER" };
    private static final String[] ENEMY_FACTION_PARTICLE = { "FLAME" };

    private static final String KEY_ENABLED = "claims.border-particles-enabled";
    private static final String KEY_DENSITY = "claims.particle-density";
    private static final String KEY_VIEW_RADIUS = "claims.view-distance-chunks";
    private static final String KEY_MAX_POINTS = "claims.max-points-per-player";
    private static final String KEY_REFRESH = "claims.particle-refresh-ticks";

    private final MineClansAPI api;
    private final ConcurrentHashMap<UUID, ViewerState> viewers = new ConcurrentHashMap<>();
    private volatile ClaimBorderGeometry.Settings settings = defaults();
    private volatile long runTick;
    private int runs;

    public ClaimedChunksParticleTask() {
        this.api = MineClans.getInstance().getAPI();
    }

    public void tick() {
        runs++;
        runTick = runs * CHECK_PERIOD_TICKS;
        settings = readSettings();
        if (!settings.enabled) {
            viewers.clear();
            return;
        }

        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        if (online.isEmpty()) {
            return;
        }
        for (Player player : online) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            // Only map viewers get a region task. Everyone else loses their state here, so
            // a later toggle-on starts with a fresh draw.
            FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager()
                    .getIfCached(player.getUniqueId());
            if (factionPlayer == null || !factionPlayer.isMapViewer()) {
                viewers.remove(player.getUniqueId());
                continue;
            }
            ViewerState state = viewers.computeIfAbsent(player.getUniqueId(), ViewerState::new);
            state.player = player;
            MineClans.runForEntity(player, state.draw);
        }
        if (runs % SWEEP_EVERY_RUNS == 0) {
            viewers.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        }
    }

    private void drawForViewer(ViewerState state) {
        Player player = state.player;
        if (player == null || !player.isOnline()) {
            return;
        }
        FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager()
                .getIfCached(player.getUniqueId());
        if (factionPlayer == null || !factionPlayer.isMapViewer()) {
            return;
        }
        ClaimBorderGeometry.Settings current = settings;
        Location playerLoc = player.getLocation();
        World world = playerLoc.getWorld();
        int chunkX = playerLoc.getBlockX() >> 4;
        int chunkZ = playerLoc.getBlockZ() >> 4;

        boolean moved = !state.hasChunk || chunkX != state.chunkX || chunkZ != state.chunkZ
                || !world.getName().equals(state.worldName);
        boolean due = runTick - state.lastDrawTick >= current.refreshTicks;
        if (!moved && !due) {
            return;
        }

        // Cache-only lookup: the particle task must never block on a faction load.
        Faction faction = factionPlayer.getFactionIfCached();
        int samples = current.maxSamples(Y_LAYERS);
        state.ensureCapacity(samples);
        state.claims = api.getClaimedChunks();
        state.worldName = world.getName();
        state.viewerOwner = faction == null ? null : faction.getId();
        state.hasChunk = true;
        state.chunkX = chunkX;
        state.chunkZ = chunkZ;
        state.lastDrawTick = runTick;

        ClaimBorderGeometry.collect(state, state.viewerOwner, chunkX, chunkZ, current.viewRadius,
                current.pointsPerEdge(), state.points);

        if (state.location == null || state.location.getWorld() != world) {
            state.location = new Location(world, 0, 0, 0);
        }
        Location loc = state.location;
        double baseY = playerLoc.getY() + 1;
        for (int i = 0; i < state.points.size(); i++) {
            String[] particle = state.points.isOwn(i) ? SAME_FACTION_PARTICLE : ENEMY_FACTION_PARTICLE;
            loc.setX(state.points.x(i));
            loc.setZ(state.points.z(i));
            for (int layer = LOWEST_LAYER_OFFSET; layer < LOWEST_LAYER_OFFSET + Y_LAYERS; layer++) {
                loc.setY(baseY + layer);
                ParticleUtil.spawnParticle(player, loc, 1, particle);
            }
        }
    }

    private ClaimBorderGeometry.Settings readSettings() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getCfg() == null) {
            return defaults();
        }
        ConfigWrapper cfg = plugin.getCfg();
        ClaimBorderGeometry.Settings def = defaults();
        boolean enabled = cfg.getBoolean(KEY_ENABLED, def.enabled);
        double density = cfg.contains(KEY_DENSITY) ? cfg.getDouble(KEY_DENSITY) : def.density;
        int radius = cfg.getInt(KEY_VIEW_RADIUS, def.viewRadius);
        int maxPoints = cfg.getInt(KEY_MAX_POINTS, def.maxSpawns);
        int refresh = cfg.getInt(KEY_REFRESH, (int) def.refreshTicks);
        return new ClaimBorderGeometry.Settings(enabled, density, radius, maxPoints, refresh);
    }

    private static ClaimBorderGeometry.Settings defaults() {
        return new ClaimBorderGeometry.Settings(true, 0.5, 1, 400, 20L);
    }

    /** Per-viewer state. Only the viewer's own region thread touches the buffers. */
    private final class ViewerState implements ClaimBorderGeometry.Ownership {
        final UUID playerId;
        final Runnable draw = () -> drawForViewer(this);
        Player player;
        boolean hasChunk;
        int chunkX;
        int chunkZ;
        String worldName;
        long lastDrawTick = Long.MIN_VALUE / 4;
        ClaimedChunks claims;
        Object viewerOwner;
        ClaimBorderGeometry.Points points = new ClaimBorderGeometry.Points(0);
        Location location;

        ViewerState(UUID playerId) {
            this.playerId = playerId;
        }

        void ensureCapacity(int samples) {
            if (points.capacity() != samples) {
                points = new ClaimBorderGeometry.Points(samples);
            }
        }

        @Override
        public Object ownerOf(int chunkX, int chunkZ) {
            ChunkCoordinate claim = claims.getChunkAt(chunkX, chunkZ, worldName);
            return claim == null ? null : claim.getFactionId();
        }
    }

    public static ScheduledTaskHandle start(long interval) {
        if (MineClans.scheduler() == null) {
            return ScheduledTaskHandle.noop();
        }
        ClaimedChunksParticleTask task = new ClaimedChunksParticleTask();
        return MineClans.scheduler().runTaskTimer(task::tick, 0L, interval);
    }
}
