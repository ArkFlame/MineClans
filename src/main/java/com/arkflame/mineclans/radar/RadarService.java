package com.arkflame.mineclans.radar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.BloodbathSettings;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.Titles;

/**
 * Per-viewer radar state and the action-bar renderer. Toggled with /f radar. Each tick hops to every viewer's own
 * region and scans the online players in that viewer's world. While a Bloodbath is running, nearby players are also
 * shown to everyone as enemies, without needing the toggle.
 *
 * <p>Renderer chain: PacketEvents glow is not implemented in this build, so the action-bar compass is used on every
 * version. The choice is logged once.
 */
public final class RadarService {
    public static final String PERMISSION = "mineclans.radar";
    public static final String FEATURE = "radar";

    private static final RadarService INSTANCE = new RadarService();

    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final AtomicBoolean rendererLogged = new AtomicBoolean(false);

    private RadarService() {
    }

    public static RadarService getInstance() {
        return INSTANCE;
    }

    /** Per-viewer state. The target buffer is reused every tick, owned by that viewer's region thread. */
    static final class Viewer {
        final List<RadarRules.Target> buffer = new ArrayList<>(32);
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

    /** Drops the viewer state on quit so the map cannot grow with departed players. */
    public void forget(UUID playerId) {
        viewers.remove(playerId);
    }

    /** One timer pass: renders for toggled viewers and, during a Bloodbath, for every online player. */
    public void tick(MineClans plugin) {
        boolean reveal = bloodbathRevealing(plugin);
        if (viewers.isEmpty() && !reveal) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            Viewer state = viewers.get(player.getUniqueId());
            if (state == null && !reveal) {
                continue;
            }
            if (state == null) {
                state = new Viewer();
            }
            final Viewer viewerState = state;
            MineClans.runForEntity(player, () -> render(plugin, player, viewerState, reveal));
        }
        // Drop state for players who are no longer online.
        for (UUID id : viewers.keySet()) {
            if (Bukkit.getPlayer(id) == null) {
                viewers.remove(id);
            }
        }
    }

    /** True while a Bloodbath is running; its reveal applies to all players, not only toggled viewers. */
    static boolean bloodbathRevealing(MineClans plugin) {
        if (plugin == null || plugin.getAPI() == null) {
            return false;
        }
        ClanEvent event = plugin.getAPI().getCurrentEvent();
        return event != null && event.isBloodbath() && event.isActive();
    }

    void render(MineClans plugin, Player viewer, Viewer state, boolean bloodbath) {
        if (!viewer.isOnline()) {
            return;
        }
        logRendererOnce(plugin);
        RadarSettings settings = RadarSettings.read(plugin);
        if (!settings.isEnabled()) {
            return;
        }
        boolean includeEnemies = settings.isIncludeEnemies() || bloodbath;
        double radius = settings.getRadius();
        ClanEvent event = bloodbath ? plugin.getAPI().getCurrentEvent() : null;
        if (event != null && event.isBloodbath() && event.isActive()) {
            BloodbathSettings bb = event.getConfig().getBloodbath();
            radius = bb.isRevealAll() ? Double.MAX_VALUE : bb.getRevealRadius();
        } else {
            bloodbath = false;
        }

        FactionPlayer self = plugin.getAPI().getFactionPlayer(viewer);
        Faction myClan = self == null ? null : self.getFaction();
        String myId = myClan == null ? null : myClan.getId().toString();

        state.buffer.clear();
        Location from = viewer.getLocation();
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(viewer)) {
                continue;
            }
            Location to = other.getLocation();
            if (to.getWorld() == null || !to.getWorld().equals(from.getWorld())) {
                continue;
            }
            double dx = to.getX() - from.getX();
            double dy = to.getY() - from.getY();
            double dz = to.getZ() - from.getZ();
            if (!RadarRules.inRadius(dx, dy, dz, radius)) {
                continue;
            }
            FactionPlayer theirs = plugin.getAPI().getFactionPlayer(other);
            Faction theirClan = theirs == null ? null : theirs.getFaction();
            String theirId = theirClan == null ? null : theirClan.getId().toString();
            boolean allied = myClan != null && theirClan != null
                    && myClan.getRelationType(theirClan.getId()) == RelationType.ALLY;
            RadarRules.Relation relation = RadarRules.classify(myId, theirId, allied, includeEnemies);
            if (bloodbath && relation == RadarRules.Relation.IGNORE) {
                relation = RadarRules.Relation.ENEMY;
            }
            if (relation == RadarRules.Relation.IGNORE) {
                continue;
            }
            state.buffer.add(new RadarRules.Target(other.getName(), relation, dx * dx + dy * dy + dz * dz, dx, dz));
        }
        if (state.buffer.isEmpty()) {
            return;
        }

        List<RadarRules.Target> nearest = RadarRules.nearest(state.buffer, settings.getMaxTargets());
        StringBuilder line = new StringBuilder();
        float yaw = from.getYaw();
        for (RadarRules.Target target : nearest) {
            if (line.length() > 0) {
                line.append("  ");
            }
            line.append(settings.colourFor(target.relation)).append(RadarRules.arrowFor(yaw, target.dx, target.dz))
                    .append(' ').append(target.name).append(' ')
                    .append((int) Math.sqrt(target.distanceSq)).append('m');
        }
        Titles.sendActionBar(viewer, line.toString());
    }

    private void logRendererOnce(MineClans plugin) {
        if (rendererLogged.compareAndSet(false, true) && plugin != null) {
            boolean packetEvents = Bukkit.getPluginManager().getPlugin("packetevents") != null;
            plugin.getLogger().info("Radar renderer: action-bar compass."
                    + (packetEvents ? " PacketEvents is present but the glow renderer is not in this build." : ""));
        }
    }
}
