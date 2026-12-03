package com.arkflame.mineclans.effects;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Draws the borders of nearby claimed chunks for a single player. Rendering is
 * client-side only, so every viewer sees their own relation colours.
 */
public final class BorderService {
    public static final String FEATURE = "border-effects";
    public static final String PERMISSION = "mineclans.borders";
    private static final long THROTTLE_MILLIS = 500L;
    private static final long TASK_PERIOD_TICKS = 10L;

    public static final class State {
        private volatile boolean enabled;
        private volatile long expiresAt;
        private volatile String lastChunk;
        private volatile long lastDrawAt;
    }

    private final Plugin plugin;
    private final boolean enabled;
    private final long durationMillis;
    private final int radius;
    private final double spacing;
    private final BorderPalette palette;
    private final BorderRenderer renderer;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private volatile ScheduledTaskHandle task;

    public BorderService(Plugin plugin) {
        this.plugin = plugin;
        ConfigurationSection config = new ConfigWrapper(plugin, FEATURE + ".yml").saveDefault().load().getConfig();
        enabled = config.getBoolean("enabled", true);
        durationMillis = Math.max(1L, config.getLong("duration-seconds", 10L)) * 1000L;
        radius = Math.max(0, config.getInt("radius-chunks", 2));
        spacing = BorderGeometry.clampSpacing(config.getDouble("spacing", 4.0));
        palette = BorderPalette.fromSection(config.getConfigurationSection("colors"));
        renderer = enableIfPossible(plugin, enabled && config.getBoolean("use-packetevents", true),
                config.getString("particle", "VILLAGER_HAPPY"));
    }

    private static BorderRenderer enableIfPossible(Plugin plugin, boolean packetEvents, String particle) {
        if (packetEvents && hasPacketEvents(plugin)) {
            BorderRenderer renderer = instantiate("com.arkflame.mineclans.effects.PacketBorderRenderer");
            if (renderer != null) {
                return renderer;
            }
            // Present and enabled, but the renderer did not load (for example an incompatible PacketEvents API).
            plugin.getLogger().warning("PacketEvents border renderer could not be loaded; using Bukkit particles.");
        }
        return new BukkitBorderRenderer(particle);
    }

    /** PacketEvents classes are only touched when the plugin is present and enabled. */
    static boolean hasPacketEvents(Plugin plugin) {
        if (plugin == null) {
            return false;
        }
        Plugin dependency = plugin.getServer().getPluginManager().getPlugin("packetevents");
        return dependency != null && dependency.isEnabled();
    }

    static BorderRenderer instantiate(String className) {
        try {
            Class<?> type = Class.forName(className);
            Method create = type.getDeclaredMethod("create");
            create.setAccessible(true);
            Object renderer = create.invoke(null);
            return renderer instanceof BorderRenderer ? (BorderRenderer) renderer : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    static GlowRenderer instantiateGlow(String className) {
        try {
            Class<?> type = Class.forName(className);
            Method create = type.getDeclaredMethod("create");
            create.setAccessible(true);
            Object renderer = create.invoke(null);
            return renderer instanceof GlowRenderer ? (GlowRenderer) renderer : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    public void start() {
        if (!enabled || plugin == null || MineClans.scheduler() == null) {
            return;
        }
        task = MineClans.scheduler().runTaskTimer(this::tick, TASK_PERIOD_TICKS, TASK_PERIOD_TICKS);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isToggled(Player player) {
        State state = states.get(player.getUniqueId());
        return state != null && state.enabled;
    }

    /** Toggles the permanent border view for one player. */
    public boolean toggle(Player player) {
        State state = state(player);
        state.enabled = !state.enabled;
        state.expiresAt = 0L;
        if (state.enabled) {
            state.lastChunk = null;
            draw(player, System.currentTimeMillis());
        } else {
            clear(player);
        }
        return state.enabled;
    }

    /** Shows the borders for {@code duration-seconds} after a claim or an entry. */
    public void highlight(Player player) {
        if (!enabled) {
            return;
        }
        State state = state(player);
        state.expiresAt = System.currentTimeMillis() + durationMillis;
        state.lastChunk = null;
        draw(player, System.currentTimeMillis());
    }

    /**
     * Called from the move listener only when the player actually changed
     * chunk. Redraws are throttled; the temporary window starts when stepping
     * into claimed land.
     */
    public void onChunkChange(Player player, int chunkX, int chunkZ, String worldName) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        State state = state(player);
        String key = BorderGeometry.chunkKey(worldName, chunkX, chunkZ);
        boolean claimed = owner(plugin, chunkX, chunkZ, worldName) != null;
        if (claimed) {
            state.expiresAt = now + durationMillis;
        }
        if (!BorderGeometry.active(state.enabled, state.expiresAt, now)) {
            return;
        }
        if (!BorderGeometry.needsRefresh(state.lastChunk, key)) {
            return;
        }
        if (now - state.lastDrawAt < THROTTLE_MILLIS) {
            return;
        }
        state.lastChunk = key;
        draw(player, now);
    }

    private void tick() {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            State state = states.get(player.getUniqueId());
            // Permanent borders are redrawn on chunk change; only the timed
            // claim/enter window needs a periodic refresh while it is active.
            if (state == null || state.expiresAt <= now) {
                continue;
            }
            if (now - state.lastDrawAt < THROTTLE_MILLIS) {
                continue;
            }
            MineClans.runForEntity(player, () -> {
                if (player.isOnline()) {
                    draw(player, System.currentTimeMillis());
                }
            });
        }
    }

    private void draw(Player player, long now) {
        if (player == null || !player.isOnline()) {
            return;
        }
        State state = states.get(player.getUniqueId());
        if (state == null) {
            return;
        }
        state.lastDrawAt = now;
        Location location = player.getLocation();
        int centerX = location.getBlockX() >> 4;
        int centerZ = location.getBlockZ() >> 4;
        String worldName = player.getWorld().getName();
        double y = location.getY() + 1.0;
        Faction own = ownFaction(player);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int chunkX = centerX + dx;
                int chunkZ = centerZ + dz;
                UUID ownerId = owner(plugin, chunkX, chunkZ, worldName);
                if (ownerId == null) {
                    continue;
                }
                boolean north = exposed(ownerId, chunkX, chunkZ - 1, worldName);
                boolean east = exposed(ownerId, chunkX + 1, chunkZ, worldName);
                boolean south = exposed(ownerId, chunkX, chunkZ + 1, worldName);
                boolean west = exposed(ownerId, chunkX - 1, chunkZ, worldName);
                List<BorderGeometry.Point> points = BorderGeometry.border(chunkX, chunkZ, spacing, north, east,
                        south, west);
                if (points.isEmpty()) {
                    continue;
                }
                renderer.draw(player, points, y, relation(own, ownerId), palette);
            }
        }
    }

    private boolean exposed(UUID ownerId, int chunkX, int chunkZ, String worldName) {
        UUID neighbour = owner(plugin, chunkX, chunkZ, worldName);
        return neighbour == null || !neighbour.equals(ownerId);
    }

    private static UUID owner(Plugin plugin, int chunkX, int chunkZ, String worldName) {
        if (!(plugin instanceof MineClans)) {
            return null;
        }
        if (((MineClans) plugin).getClaimedChunks() == null) {
            return null;
        }
        ChunkCoordinate claim = ((MineClans) plugin).getClaimedChunks().getChunkAt(chunkX, chunkZ, worldName);
        return claim == null ? null : claim.getFactionId();
    }

    private Faction ownFaction(Player player) {
        if (!(plugin instanceof MineClans) || ((MineClans) plugin).getFactionPlayerManager() == null) {
            return null;
        }
        FactionPlayer factionPlayer = ((MineClans) plugin).getFactionPlayerManager()
                .getIfCached(player.getUniqueId());
        return factionPlayer == null ? null : factionPlayer.getFactionIfCached();
    }

    static BorderRelation relation(Faction own, UUID ownerId) {
        if (ownerId == null) {
            return BorderRelation.WILDERNESS;
        }
        if (own == null) {
            return BorderRelation.WILDERNESS;
        }
        if (ownerId.equals(own.getId())) {
            return BorderRelation.OWN;
        }
        Faction other = MineClans.getInstance().getFactionManager().getFactionIfCached(ownerId);
        if (other == null) {
            return BorderRelation.WILDERNESS;
        }
        RelationType type = MineClans.getInstance().getFactionManager().getEffectiveRelation(own, other);
        switch (type) {
            case SAME_FACTION:
                return BorderRelation.OWN;
            case ALLY:
                return BorderRelation.ALLY;
            case ENEMY:
                return BorderRelation.ENEMY;
            default:
                return BorderRelation.NEUTRAL;
        }
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    public void quit(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null) {
            renderer.clear(player);
        }
    }

    private void clear(Player player) {
        renderer.clear(player);
        State state = states.get(player.getUniqueId());
        if (state != null) {
            state.expiresAt = 0L;
        }
    }

    public void shutdown() {
        ScheduledTaskHandle running = task;
        task = null;
        if (running != null) {
            running.cancel();
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            try {
                renderer.clear(player);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.FINE, "Could not clear claim border", error);
            }
        }
        states.clear();
        try {
            renderer.clearAll();
            renderer.shutdown();
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.FINE, "Could not shut down claim borders", error);
        }
    }
}
