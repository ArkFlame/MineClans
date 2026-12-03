package com.arkflame.mineclans.holograms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.NumberUtil;

/** Selects the first supported soft-linked hologram provider. */
public final class HologramService {
    private final Plugin plugin;
    private final SchedulerProvider scheduler;
    private final Set<Runnable> active = ConcurrentHashMap.newKeySet();
    private HologramBackend backend;
    private boolean showOnClaimEnter;
    private double distance;
    private long durationTicks;
    private List<String> templates;

    public HologramService(Plugin plugin, SchedulerProvider scheduler) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        reload();
    }

    /** Re-reads holograms.yml, rebuilding the backend and display settings. */
    public synchronized void reload() {
        removeActive();
        ConfigurationSection config = new ConfigWrapper(plugin, "holograms.yml").saveDefault().load().getConfig();
        Display display = parse(config);
        backend = display.enabled ? selectBackend() : null;
        showOnClaimEnter = backend != null && display.showOnClaimEnter;
        distance = display.distance;
        durationTicks = display.durationTicks;
        templates = display.templates;
    }

    /**
     * Reads the display settings without touching the server, so the
     * {@code enabled: false} toggle can be asserted by tests.
     */
    static Display parse(ConfigurationSection config) {
        boolean enabled = config.getBoolean("enabled", true);
        double configuredDistance = config.getDouble("distance", 2.0);
        List<String> templates;
        if (!enabled) {
            templates = java.util.Collections.emptyList();
        } else if (config.contains("lines")) {
            templates = config.getStringList("lines");
        } else {
            templates = Arrays.asList("&6{faction}", "&eMembers: &f{members}",
                    "&ePower: &f{power}", "&eClaims: &f{claims}");
        }
        return new Display(enabled, enabled && config.getBoolean("show-on-claim-enter", false),
                Double.isFinite(configuredDistance) && configuredDistance >= 0 ? configuredDistance : 2.0,
                Math.max(1, config.getLong("duration-ticks", 100)), templates);
    }

    public static final class Display {
        public final boolean enabled;
        public final boolean showOnClaimEnter;
        public final double distance;
        public final long durationTicks;
        public final List<String> templates;

        Display(boolean enabled, boolean showOnClaimEnter, double distance, long durationTicks,
                List<String> templates) {
            this.enabled = enabled;
            this.showOnClaimEnter = showOnClaimEnter;
            this.distance = distance;
            this.durationTicks = durationTicks;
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
        if (backend == null || templates.isEmpty()) {
            return;
        }
        Location eye = player.getEyeLocation();
        Location target = eye.clone().add(eye.getDirection().multiply(distance));
        target.setY(eye.getY());
        List<String> lines = format(templates, faction.getDisplayName(), faction.getMembers().size(),
                NumberUtil.formatPower(faction.getPower()), faction.getClaimedLandCount());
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

    static List<String> format(List<String> templates, String faction, int members, String power, int claims) {
        List<String> lines = new ArrayList<>(templates.size());
        for (String template : templates) {
            lines.add(ChatColor.translateAlternateColorCodes('&', template
                    .replace("{members}", String.valueOf(members)).replace("{power}", power)
                    .replace("{claims}", String.valueOf(claims)).replace("{faction}", faction)));
        }
        return lines;
    }

    static boolean isAir(String material) {
        return "AIR".equals(material) || "CAVE_AIR".equals(material) || "VOID_AIR".equals(material);
    }

    private void spawn(Player player, Location target, List<String> lines) {
        try {
            HologramBackend.Removal removal = backend.show(player, target, lines);
            Runnable[] holder = new Runnable[1];
            Runnable cleanup = () -> {
                active.remove(holder[0]);
                try {
                    removal.run();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove faction hologram", error);
                }
            };
            holder[0] = cleanup;
            active.add(cleanup);
            ScheduledTaskHandle handle;
            if (backend.followsViewer()) {
                handle = scheduler.runTaskForEntity(player, cleanup, null, durationTicks);
            } else {
                handle = scheduler.runTaskLaterForLocation(target, cleanup, durationTicks);
            }
            if (handle == null) {
                active.remove(cleanup);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not show faction hologram", error);
        }
    }

    /** Removes every live hologram and packet entity before shutdown. */
    public void shutdown() {
        removeActive();
        backend = null;
    }

    private void removeActive() {
        for (Runnable removal : new ArrayList<>(active)) {
            active.remove(removal);
            try {
                removal.run();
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
