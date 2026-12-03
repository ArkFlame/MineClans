package com.arkflame.mineclans.holograms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.utils.NumberUtil;

/** Selects the first supported soft-linked hologram provider. */
public final class HologramService {
    private final Plugin plugin;
    private final SchedulerProvider scheduler;
    private final Map<UUID, Runnable> active = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastShown = new ConcurrentHashMap<>();
    private HologramBackend backend;
    private boolean showOnClaimEnter;
    private double distance;
    private double offset;
    private long durationTicks;
    private long throttleMillis;
    private List<String> templates;

    public HologramService(Plugin plugin, SchedulerProvider scheduler) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        reload();
    }

    /** Re-reads holograms.yml, rebuilding the backend and display settings. */
    public synchronized void reload() {
        removeActive();
        lastShown.clear();
        ConfigurationSection config = new ConfigWrapper(plugin, "holograms.yml").saveDefault().load().getConfig();
        Display display = parse(config);
        backend = display.enabled ? selectBackend() : null;
        showOnClaimEnter = backend != null && display.showOnClaimEnter;
        distance = display.distance;
        offset = display.offset;
        durationTicks = display.durationTicks;
        throttleMillis = display.throttleTicks * 50L;
        templates = display.templates;
    }

    /**
     * Reads the display settings without touching the server, so the
     * {@code enabled: false} toggle can be asserted by tests.
     */
    static Display parse(ConfigurationSection config) {
        boolean enabled = config.getBoolean("enabled", true);
        double configuredDistance = config.getDouble("distance", 2.5);
        List<String> templates;
        if (!enabled) {
            templates = Collections.emptyList();
        } else if (config.contains("lines")) {
            templates = config.getStringList("lines");
        } else {
            templates = Arrays.asList("&6{faction}", "&eMembers: &f{members}",
                    "&ePower: &f{power}", "&eClaims: &f{claims}");
        }
        double configuredOffset = config.getDouble("offset", 0.0);
        return new Display(enabled, enabled && config.getBoolean("show-on-claim-enter", false),
                Double.isFinite(configuredDistance) && configuredDistance >= 0 ? configuredDistance : 2.0,
                Double.isFinite(configuredOffset) ? configuredOffset : 0.0,
                Math.max(1, config.getLong("duration-ticks", 100)),
                Math.max(0, config.getLong("throttle-seconds", 5)), templates);
    }

    public static final class Display {
        public final boolean enabled;
        public final boolean showOnClaimEnter;
        public final double distance;
        public final double offset;
        public final long durationTicks;
        public final long throttleTicks;
        public final List<String> templates;

        Display(boolean enabled, boolean showOnClaimEnter, double distance, double offset, long durationTicks,
                long throttleTicks, List<String> templates) {
            this.enabled = enabled;
            this.showOnClaimEnter = showOnClaimEnter;
            this.distance = distance;
            this.offset = offset;
            this.durationTicks = durationTicks;
            this.throttleTicks = throttleTicks;
            this.templates = templates;
        }
    }

    private HologramBackend selectBackend() {
        HologramBackend selected = loadBackend("DecentHolograms", loader -> new DecentHologramsBackend(loader, scheduler));
        if (selected == null) {
            selected = loadBackend("FancyHolograms", loader -> new FancyHologramsBackend(loader, scheduler));
        }
        return selected != null ? selected : loadBackend("packetevents", loader -> new PacketEventsBackend());
    }

    private HologramBackend loadBackend(String name, BackendFactory factory) {
        Plugin dependency = plugin.getServer().getPluginManager().getPlugin(name);
        if (dependency == null || !dependency.isEnabled()) {
            return null;
        }
        try {
            return factory.create(dependency.getClass().getClassLoader());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not use hologram backend " + name, error);
            return null;
        }
    }

    public boolean showsOnClaimEnter() {
        return showOnClaimEnter;
    }

    // Invoked on the player's owning thread by the command or move listener.
    public void show(Player player, Faction faction) {
        if (backend == null || templates.isEmpty() || faction == null || player == null) {
            return;
        }
        if (!claimThrottle(player)) {
            return;
        }
        Location eye = player.getEyeLocation();
        Location target = placement(player, eye);
        List<String> lines = format(templates, faction);
        Runnable checkLocation = () -> {
            World world = target.getWorld();
            if (world == null || !world.isChunkLoaded(target.getBlockX() >> 4, target.getBlockZ() >> 4)
                    || !isAir(target.getBlock().getType().name())) {
                return;
            }
            if (backend.followsViewer() && !scheduler.isOwnedByCurrentRegion(player)) {
                scheduler.runTaskForEntity(player, () -> {
                    if (player.getWorld().equals(world)) {
                        spawn(player, target, lines);
                    }
                });
            } else {
                spawn(player, target, lines);
            }
        };
        if (scheduler.isOwnedByCurrentRegion(target)) {
            checkLocation.run();
        } else {
            scheduler.runTaskForLocation(target, checkLocation);
        }
    }

    private boolean claimThrottle(Player player) {
        if (throttleMillis <= 0) {
            return true;
        }
        long now = System.currentTimeMillis();
        Long previous = lastShown.get(player.getUniqueId());
        if (previous != null && now - previous < throttleMillis) {
            return false;
        }
        lastShown.put(player.getUniqueId(), now);
        return true;
    }

    /** Places the hologram at eye height in front of the player, toward the chunk center. */
    private Location placement(Player player, Location eye) {
        Location chunkCenter = new Location(eye.getWorld(), (player.getLocation().getBlockX() >> 4) * 16 + 8,
                eye.getY(), (player.getLocation().getBlockZ() >> 4) * 16 + 8);
        Vector direction = chunkCenter.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 0.0001) {
            direction = eye.getDirection();
        } else {
            direction = direction.normalize();
        }
        Location target = eye.clone().add(direction.multiply(distance));
        target.setY(eye.getY() + offset);
        return target;
    }

    static List<String> format(List<String> templates, Faction faction) {
        String owner = faction.getOwnerName() == null ? "Unknown" : faction.getOwnerName();
        return format(templates, faction.getDisplayName(), owner, faction.getMembers().size(),
                faction.getOnlineMemberCount(), NumberUtil.formatPower(faction.getPower()),
                NumberUtil.formatPower(faction.getMaxPower()), faction.getClaimedLandCount(), upgrades(faction));
    }

    static List<String> format(List<String> templates, String faction, int members, String power, int claims) {
        return format(templates, faction, "Unknown", members, members, power, power, claims, "None");
    }

    static List<String> format(List<String> templates, String faction, String owner, int members, int online,
            String power, String maxPower, int claims, String upgrades) {
        List<String> lines = new ArrayList<>(templates.size());
        for (String template : templates) {
            lines.add(ChatColor.translateAlternateColorCodes('&', template
                    .replace("{faction}", faction).replace("{owner}", owner)
                    .replace("{members}", String.valueOf(members)).replace("{online}", String.valueOf(online))
                    .replace("{power}", power).replace("{max_power}", maxPower)
                    .replace("{claims}", String.valueOf(claims)).replace("{upgrades}", upgrades)));
        }
        return lines;
    }

    private static String upgrades(Faction faction) {
        StringBuilder builder = new StringBuilder();
        for (UpgradeType type : UpgradeType.values()) {
            if (builder.length() > 0) {
                builder.append(" &7| ");
            }
            builder.append("&f").append(type.title).append(" &e").append(faction.getUpgradeLevel(type));
        }
        return builder.toString();
    }

    static boolean isAir(String material) {
        return "AIR".equals(material) || "CAVE_AIR".equals(material) || "VOID_AIR".equals(material);
    }

    private void spawn(Player player, Location target, List<String> lines) {
        UUID playerId = player.getUniqueId();
        try {
            HologramBackend.Removal removal = backend.show(player, target, lines);
            Runnable[] holder = new Runnable[1];
            Runnable cleanup = () -> {
                active.remove(playerId, holder[0]);
                try {
                    removal.run();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
                }
            };
            holder[0] = cleanup;
            Runnable previous = active.put(playerId, cleanup);
            if (previous != null && previous != cleanup) {
                previous.run();
            }
            ScheduledTaskHandle handle;
            if (backend.followsViewer()) {
                handle = scheduler.runTaskForEntity(player, cleanup, null, durationTicks);
            } else {
                handle = scheduler.runTaskLaterForLocation(target, cleanup, durationTicks);
            }
            if (handle == null) {
                active.remove(playerId, cleanup);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not show clan hologram", error);
        }
    }

    /** Removes the player's live hologram, for example when they leave the claim. */
    public void hide(Player player) {
        if (player == null) {
            return;
        }
        Runnable removal = active.remove(player.getUniqueId());
        if (removal != null) {
            try {
                removal.run();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
            }
        }
    }

    /** Removes every live hologram and packet entity before shutdown. */
    public void shutdown() {
        removeActive();
        lastShown.clear();
        backend = null;
    }

    private void removeActive() {
        for (Map.Entry<UUID, Runnable> entry : new ArrayList<>(active.entrySet())) {
            active.remove(entry.getKey(), entry.getValue());
            try {
                entry.getValue().run();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not remove faction hologram", error);
            }
        }
    }

    @FunctionalInterface
    private interface BackendFactory {
        HologramBackend create(ClassLoader loader) throws ReflectiveOperationException;
    }
}
