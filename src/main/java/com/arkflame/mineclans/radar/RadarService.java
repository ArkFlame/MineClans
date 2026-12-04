package com.arkflame.mineclans.radar;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.BaseRevealHint;
import com.arkflame.mineclans.events.BloodbathSettings;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.particle.ParticleUtil;

/**
 * Radar state and the action-bar renderer, toggled with /f radar.
 *
 * <p>Thread model. Each timer pass hops to every online player's own region ({@link MineClans#runForEntity}) and, in
 * that hop, writes that player's {@link RadarSnapshot}. A viewer then renders from the snapshot map only, so no thread
 * reads another player's live Bukkit state. A Bloodbath death check reads the killer's snapshot the same way. The
 * snapshot map is a {@link ConcurrentHashMap}, pruned on quit and by the timer.
 *
 * <p>Snapshots are at most one radar interval old (10 ticks by default). Rendering is the only cost of a viewer:
 * per-pass allocation is limited to one snapshot per player whose position changed, and the action-bar string only when
 * the frame changes or on the keepalive.
 *
 * <p>Renderer: the action-bar compass on every version. The optional team-colour glow ({@code glow.enabled}, PacketEvents,
 * 1.9+ viewers) and the particle trail ({@code trail.enabled}) are off by default; see radar.yml.
 */
public final class RadarService {
    public static final String PERMISSION = "mineclans.radar";
    public static final String FEATURE = "radar";

    private static final RadarService INSTANCE = new RadarService();

    /** Toggled viewers. */
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    /** Bloodbath reveal viewers: every online player sees the reveal without toggling radar on. Reused per player. */
    private final Map<UUID, Viewer> revealViewers = new ConcurrentHashMap<>();
    /** Latest position of every player, written by that player's own region thread. */
    private final Map<UUID, RadarSnapshot> snapshots = new ConcurrentHashMap<>();
    /** Entity id of each player, written by that player's own region next to the snapshot (the glow needs it). */
    private final Map<UUID, Integer> entityIds = new ConcurrentHashMap<>();
    private final AtomicBoolean rendererLogged = new AtomicBoolean(false);
    private final AtomicBoolean glowTried = new AtomicBoolean(false);
    private final AtomicLong passes = new AtomicLong();
    private volatile RadarSettings settings;
    /** Team-colour glow sink, created once when glow.enabled is first seen on a run with PacketEvents. Null otherwise. */
    private volatile RadarGlowSink glow;

    /** Most targets glowed or trailed per viewer and pass: the glow covers the radius, not only the compass's top few. */
    static final int GLOW_CAP = 20;

    private RadarService() {
    }

    public static RadarService getInstance() {
        return INSTANCE;
    }

    /** Per-viewer state. The top-K buffer is preallocated and only touched by that viewer's region thread. */
    static final class Viewer {
        final RadarTopK top = new RadarTopK();
        long sentPass = Long.MIN_VALUE;
    }

    /** Flips the toggle; returns true when radar is now on. */
    public boolean toggle(UUID playerId) {
        if (viewers.remove(playerId) != null) {
            return false;
        }
        viewers.put(playerId, new Viewer());
        return true;
    }

    public boolean isOn(UUID playerId) {
        return viewers.containsKey(playerId);
    }

    /** Latest recorded position of a player, or null when none has been recorded yet. Safe from any thread. */
    public RadarSnapshot snapshotOf(UUID playerId) {
        return snapshots.get(playerId);
    }

    /** Drops the viewer state and the snapshot on quit so the maps cannot grow with departed players. */
    public void forget(UUID playerId) {
        viewers.remove(playerId);
        revealViewers.remove(playerId);
        snapshots.remove(playerId);
        entityIds.remove(playerId);
        RadarGlowSink sink = glow;
        if (sink != null) {
            sink.forget(playerId);
        }
    }

    /** Re-reads radar.yml. Called by the reload path; the timer interval is restarted separately. */
    public void reload(MineClans plugin) {
        settings = RadarSettings.read(plugin);
    }

    private RadarSettings settings(MineClans plugin) {
        RadarSettings current = settings;
        if (current == null) {
            current = RadarSettings.read(plugin);
            settings = current;
        }
        return current;
    }

    /** One timer pass, on the async timer thread. Hops to every player's region; see the class comment. */
    public void tick(MineClans plugin) {
        ClanEvent bloodbath = currentBloodbath(plugin);
        boolean baseReveal = currentBaseReveal(plugin);
        ClanEvent scheduled = plugin.getAPI() == null ? null : plugin.getAPI().getCurrentEvent();
        boolean wanted = !viewers.isEmpty() || (scheduled != null && scheduled.isBloodbath()) || baseReveal;
        if (!wanted) {
            snapshots.clear();
            revealViewers.clear();
            return;
        }
        logRendererOnce(plugin);
        final long pass = passes.incrementAndGet();
        final RadarSettings cfg = settings(plugin);
        if (cfg.isGlowEnabled() && glow == null && glowTried.compareAndSet(false, true)
                && Bukkit.getPluginManager().getPlugin("packetevents") != null) {
            glow = PacketRadarGlow.tryCreate(plugin.getLogger());
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Viewer state = viewers.get(id);
            if (state == null && bloodbath != null) {
                state = revealViewers.computeIfAbsent(id, key -> new Viewer());
            }
            final Viewer viewer = state;
            MineClans.runForEntity(player,
                    () -> refreshAndRender(plugin, cfg, player, viewer, bloodbath, baseReveal, pass));
        }
        // Drop state for players who are no longer online.
        snapshots.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        entityIds.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        viewers.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        revealViewers.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    /** Runs on the player's own region: records the player's position, then renders if the player is a viewer. */
    private void refreshAndRender(MineClans plugin, RadarSettings cfg, Player player, Viewer viewer,
            ClanEvent bloodbath, boolean baseReveal, long pass) {
        if (!player.isOnline()) {
            return;
        }
        recordSnapshot(plugin, player, pass);
        if (baseReveal) {
            // The base-reveal hint takes the action bar while the event runs; the radar line is not sent then.
            BaseRevealHint.show(plugin, player);
            return;
        }
        if (viewer != null) {
            render(plugin, cfg, player, viewer, bloodbath, pass);
        }
    }

    /** True while a base-reveal event is running. Its hint is sent to every player from the timer pass. */
    static boolean currentBaseReveal(MineClans plugin) {
        if (plugin == null || plugin.getAPI() == null) {
            return false;
        }
        ClanEvent event = plugin.getAPI().getCurrentEvent();
        return event != null && event.isBaseReveal() && event.isActive();
    }

    /** Writes this player's position, clan and world. Allocates only when the state actually changed. */
    private void recordSnapshot(MineClans plugin, Player player, long pass) {
        UUID id = player.getUniqueId();
        Location at = player.getLocation();
        World world = at.getWorld();
        if (world == null) {
            snapshots.remove(id);
            return;
        }
        UUID clan = clanIdOf(plugin, player);
        RadarSnapshot previous = snapshots.get(id);
        if (previous != null && previous.sameState(player.getName(), world.getUID(), at.getX(), at.getY(), at.getZ(),
                clan)) {
            return;
        }
        snapshots.put(id, new RadarSnapshot(id, player.getName(), world.getUID(), at.getX(), at.getY(), at.getZ(), clan,
                pass));
        entityIds.put(id, player.getEntityId());
    }

    private static UUID clanIdOf(MineClans plugin, Player player) {
        FactionPlayer data = plugin.getAPI().getFactionPlayer(player);
        Faction clan = data == null ? null : data.getFaction();
        return clan == null ? null : clan.getId();
    }

    /** The running Bloodbath, or null. Its reveal applies to all players, not only toggled viewers. */
    static ClanEvent currentBloodbath(MineClans plugin) {
        if (plugin == null || plugin.getAPI() == null) {
            return null;
        }
        ClanEvent event = plugin.getAPI().getCurrentEvent();
        return event != null && event.isBloodbath() && event.isActive() ? event : null;
    }

    /** Builds the frame for one viewer from snapshots and sends it when it changed or the keepalive is due. */
    private void render(MineClans plugin, RadarSettings cfg, Player viewer, Viewer state, ClanEvent bloodbath,
            long pass) {
        if (!cfg.isEnabled() && bloodbath == null) {
            return;
        }
        Location from = viewer.getLocation();
        World world = from.getWorld();
        if (world == null) {
            return;
        }
        boolean reveal = bloodbath != null;
        double radius = cfg.getRadius();
        if (reveal) {
            BloodbathSettings bb = bloodbath.getConfig().getBloodbath();
            radius = bb.isRevealAll() ? Double.MAX_VALUE : bb.getRevealRadius();
        } else if (!cfg.isEnabled()) {
            return;
        }
        boolean includeEnemies = cfg.isIncludeEnemies() || reveal;

        FactionPlayer self = plugin.getAPI().getFactionPlayer(viewer);
        final Faction mine = self == null ? null : self.getFaction();
        final UUID myClan = mine == null ? null : mine.getId();
        RadarTopK.AllyLookup allies = mine == null ? NO_ALLIES : clan -> mine.getRelationType(clan) == RelationType.ALLY;

        if (!reveal && isOn(viewer.getUniqueId())) {
            glowAndTrail(cfg, viewer, from, world, myClan, allies, cfg.isIncludeEnemies());
        }
        RadarTopK top = state.top;
        top.setLimit(cfg.getMaxTargets());
        top.clear();
        UUID viewerId = viewer.getUniqueId();
        UUID worldId = world.getUID();
        double radiusSq = radius * radius;
        for (RadarSnapshot other : snapshots.values()) {
            RadarTopK.consider(top, other, viewerId, worldId, from.getX(), from.getY(), from.getZ(), radiusSq, myClan,
                    allies, includeEnemies, reveal);
        }
        if (top.size() == 0) {
            return;
        }
        boolean changed = top.prepare(from.getYaw());
        if (!changed && pass - state.sentPass < cfg.getKeepalivePasses()) {
            return;
        }
        Titles.sendActionBar(viewer, buildLine(cfg, top));
        top.markSent();
        state.sentPass = pass;
    }

    /**
     * Team-colour glow and particle trail for one toggled viewer, on the viewer's own region. Covers every target in the
     * radius (capped at {@link #GLOW_CAP}), not only the compass's nearest few. Both are off by default in radar.yml.
     */
    private void glowAndTrail(RadarSettings cfg, Player viewer, Location from, World world, UUID myClan,
            RadarTopK.AllyLookup allies, boolean includeEnemies) {
        RadarGlowSink sink = cfg.isGlowEnabled() ? glow : null;
        boolean trail = cfg.isTrailEnabled();
        if (sink == null && !trail) {
            return;
        }
        UUID viewerId = viewer.getUniqueId();
        UUID worldId = world.getUID();
        double radius = cfg.getRadius();
        Set<UUID> visible = new HashSet<>();
        for (RadarSnapshot other : snapshots.values()) {
            if (visible.size() >= GLOW_CAP) {
                break;
            }
            if (other.getPlayerId().equals(viewerId) || !worldId.equals(other.getWorldId())) {
                continue;
            }
            double dx = other.getX() - from.getX();
            double dy = other.getY() - from.getY();
            double dz = other.getZ() - from.getZ();
            if (!RadarRules.inRadius(dx, dy, dz, radius)) {
                continue;
            }
            UUID clan = other.getClanId();
            boolean allied = myClan != null && clan != null && !myClan.equals(clan) && allies.isAllied(clan);
            RadarRules.Relation relation = RadarRules.classify(myClan, clan, allied, includeEnemies);
            if (relation == RadarRules.Relation.IGNORE) {
                continue;
            }
            visible.add(other.getPlayerId());
            Integer entityId = entityIds.get(other.getPlayerId());
            if (sink != null && entityId != null) {
                sink.show(viewer, other.getPlayerId(), other.getName(), entityId, relation);
            }
            if (trail) {
                ParticleUtil.spawnParticle(viewer, new Location(world, other.getX(), other.getY() + 1.0, other.getZ()),
                        cfg.getTrailParticle(), 1, 0, 0, 0, 0);
            }
        }
        if (sink != null) {
            sink.retain(viewer, visible);
        }
    }

    /** Only built when the frame changed or the keepalive is due, so the hot path skips the string work. */
    private static String buildLine(RadarSettings cfg, RadarTopK top) {
        StringBuilder line = new StringBuilder(64);
        for (int i = 0; i < top.size(); i++) {
            if (i > 0) {
                line.append("  ");
            }
            line.append(cfg.colourFor(top.relationAt(i))).append(RadarRules.arrow(top.arrowAt(i))).append(' ')
                    .append(top.nameAt(i)).append(' ').append(top.metersAt(i)).append('m');
        }
        return line.toString();
    }

    private static final RadarTopK.AllyLookup NO_ALLIES = clan -> false;

    private void logRendererOnce(MineClans plugin) {
        if (rendererLogged.compareAndSet(false, true) && plugin != null) {
            boolean packetEvents = Bukkit.getPluginManager().getPlugin("packetevents") != null;
            plugin.getLogger().info("Radar renderer: action-bar compass."
                    + (packetEvents ? " PacketEvents is present: team glow is used when radar.yml glow.enabled is true."
                            : ""));
        }
    }
}
