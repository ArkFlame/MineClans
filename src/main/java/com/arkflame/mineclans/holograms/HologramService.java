package com.arkflame.mineclans.holograms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
import com.arkflame.mineclans.utils.NumberUtil;

/** Selects the first supported soft-linked hologram provider. */
public final class HologramService {
    private final Plugin plugin;
    private final SchedulerProvider scheduler;
    private final HologramBackend backend;
    private final boolean showOnClaimEnter;
    private final double distance;
    private final long durationTicks;
    private final List<String> templates;

    public HologramService(Plugin plugin, SchedulerProvider scheduler) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        ConfigurationSection config = new ConfigWrapper(plugin, "holograms.yml").saveDefault().load().getConfig();
        backend = config.getBoolean("enabled", true) ? selectBackend() : null;
        showOnClaimEnter = backend != null && config.getBoolean("show-on-claim-enter", false);
        double configuredDistance = config.getDouble("distance", 2.0);
        distance = Double.isFinite(configuredDistance) && configuredDistance >= 0 ? configuredDistance : 2.0;
        durationTicks = Math.max(1, config.getLong("duration-ticks", 100));
        templates = config.contains("lines") ? config.getStringList("lines") : Arrays.asList(
                "&6{faction}", "&eMembers: &f{members}", "&ePower: &f{power}", "&eClaims: &f{claims}");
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
            Runnable cleanup = () -> {
                try {
                    removal.run();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove faction hologram", error);
                }
            };
            if (backend.followsViewer()) {
                scheduler.runTaskForEntity(player, cleanup, null, durationTicks);
            } else {
                scheduler.runTaskLaterForLocation(target, cleanup, durationTicks);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not show faction hologram", error);
        }
    }

    @FunctionalInterface
    private interface BackendFactory {
        HologramBackend create(ClassLoader loader) throws ReflectiveOperationException;
    }
}
