package com.arkflame.mineclans.holograms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.logging.Level;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.arkflame.mineclans.MineClans;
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
    /** Lines set by the server owner in holograms.yml; null when the file has no {@code lines} key. */
    private List<String> customLines;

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
        Display display = parse(config, Collections.<String>emptyList());
        backend = display.enabled ? selectBackend() : null;
        showOnClaimEnter = backend != null && display.showOnClaimEnter;
        distance = display.distance;
        offset = display.offset;
        durationTicks = display.durationTicks;
        throttleMillis = display.throttleTicks * 50L;
        customLines = display.enabled && config.contains("lines") ? display.templates : null;
    }

    /**
     * Lines for one viewer: the owner's {@code lines} when configured, otherwise the
     * {@code holograms.default-lines} of that viewer's language. Never null.
     */
    static List<String> linesFor(List<String> customLines, Function<String, List<String>> viewerCatalog) {
        if (customLines != null) return customLines;
        List<String> defaults = viewerCatalog == null ? null : viewerCatalog.apply("holograms.default-lines");
        return defaults == null ? Collections.<String>emptyList() : defaults;
    }

    /**
     * Reads the display settings without touching the server, so the
     * {@code enabled: false} toggle can be asserted by tests.
     */
    static Display parse(ConfigurationSection config, List<String> defaultLines) {
        boolean enabled = config.getBoolean("enabled", true);
        double configuredDistance = config.getDouble("distance", 2.5);
        List<String> templates;
        if (!enabled) {
            templates = Collections.emptyList();
        } else if (config.contains("lines")) {
            templates = config.getStringList("lines");
        } else {
            templates = defaultLines;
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
        if (backend == null || faction == null || player == null) {
            return;
        }
        // Text follows the viewer's own language, so resolve the catalog before anything else.
        ConfigWrapper viewer = messages(player);
        List<String> templates = linesFor(customLines, viewer == null ? null : key -> viewer.getStringList(key));
        if (templates.isEmpty()) {
            return;
        }
        if (!claimThrottle(player)) {
            return;
        }
        Location eye = player.getEyeLocation();
        Location target = placement(player, eye);
        List<String> lines = format(templates, faction, labels(viewer));
        Runnable checkLocation = () -> {
            World world = target.getWorld();
            if (!player.isOnline() || world == null
                    || !world.isChunkLoaded(target.getBlockX() >> 4, target.getBlockZ() >> 4)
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
        Location feet = player.getLocation();
        double[] xz = frontOfEye(eye.getX(), eye.getZ(), eye.getYaw(), feet.getBlockX(), feet.getBlockZ(), distance);
        return new Location(eye.getWorld(), xz[0], eye.getY() + offset, xz[1]);
    }

    /**
     * Horizontal point {@code distance} blocks from the eye toward the centre of
     * the player's chunk. Standing exactly on that centre, the yaw decides the
     * direction. Pitch is ignored so looking up or down never shortens the offset.
     */
    static double[] frontOfEye(double eyeX, double eyeZ, float yawDegrees, int blockX, int blockZ,
            double distance) {
        double centerX = Math.floorDiv(blockX, 16) * 16 + 8.0;
        double centerZ = Math.floorDiv(blockZ, 16) * 16 + 8.0;
        double dx = centerX - eyeX;
        double dz = centerZ - eyeZ;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 0.0001) {
            double yaw = Math.toRadians(yawDegrees);
            dx = -Math.sin(yaw);
            dz = Math.cos(yaw);
            length = 1.0;
        }
        return new double[] {eyeX + dx / length * distance, eyeZ + dz / length * distance};
    }

    /** The catalog the viewer reads, resolved by LanguageService (stored preference, detection, then default). */
    private ConfigWrapper messages(Player viewer) {
        return plugin instanceof MineClans ? ((MineClans) plugin).getMessages(viewer) : null;
    }

    /** Localized labels from the viewer's catalog. */
    private static Labels labels(ConfigWrapper messages) {
        return messages == null ? Labels.of(key -> key) : Labels.of(key -> messages.getText(key));
    }

    /** Hologram wording that comes from the message catalogs instead of code. */
    static final class Labels {
        final String unknownOwner;
        final String noUpgrades;
        final String upgradeLine;
        final String upgradeSeparator;
        private final Function<String, String> text;

        private Labels(Function<String, String> text) {
            this.text = text;
            this.unknownOwner = text.apply("holograms.unknown-owner");
            this.noUpgrades = text.apply("holograms.no-upgrades");
            this.upgradeLine = text.apply("holograms.upgrade-line");
            this.upgradeSeparator = text.apply("holograms.upgrade-separator");
        }

        static Labels of(Function<String, String> text) {
            return new Labels(text);
        }

        String upgradeName(UpgradeType type) {
            return text.apply("holograms.upgrade-names." + type.key());
        }
    }

    static List<String> format(List<String> templates, Faction faction, Labels labels) {
        String owner = faction.getOwnerName() == null ? labels.unknownOwner : faction.getOwnerName();
        return format(templates, faction.getDisplayName(), owner, faction.getMembers().size(),
                faction.getOnlineMemberCount(), NumberUtil.formatPower(faction.getPower()),
                NumberUtil.formatPower(faction.getMaxPower()), faction.getClaimedLandCount(),
                upgrades(faction, labels));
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

    static String upgrades(Faction faction, Labels labels) {
        return upgradeSummary(labels, faction::getUpgradeLevel);
    }

    static String upgradeSummary(Labels labels, ToIntFunction<UpgradeType> level) {
        StringBuilder builder = new StringBuilder();
        for (UpgradeType type : UpgradeType.values()) {
            if (builder.length() > 0) {
                builder.append(labels.upgradeSeparator);
            }
            builder.append(labels.upgradeLine.replace("%name%", labels.upgradeName(type))
                    .replace("%level%", String.valueOf(level.applyAsInt(type))));
        }
        return builder.length() == 0 ? labels.noUpgrades : builder.toString();
    }

    static boolean isAir(String material) {
        return "AIR".equals(material) || "CAVE_AIR".equals(material) || "VOID_AIR".equals(material);
    }

    private void spawn(Player player, Location target, List<String> lines) {
        UUID playerId = player.getUniqueId();
        try {
            HologramBackend.Removal removal = backend.show(player, target, lines);
            Runnable[] holder = new Runnable[1];
            // Removal can be requested by the timer, the viewer's retirement (quit on Folia), a
            // world change, a replacement or reload. Only the first request runs the removal.
            Runnable cleanup = once(() -> {
                active.remove(playerId, holder[0]);
                try {
                    removal.run();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
                }
            });
            holder[0] = cleanup;
            Runnable previous = active.put(playerId, cleanup);
            if (previous != null && previous != cleanup) {
                previous.run();
            }
            ScheduledTaskHandle handle;
            if (backend.followsViewer()) {
                // The retired callback runs when the viewer's entity is removed, so the hologram is not leaked.
                handle = scheduler.runTaskForEntity(player, cleanup, cleanup, durationTicks);
            } else {
                handle = scheduler.runTaskLaterForLocation(target, cleanup, durationTicks);
            }
            if (handle == null) {
                // No task will ever remove it, so remove the hologram now.
                cleanup.run();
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

    /**
     * Called when a player leaves the server: removes their hologram now (not after the timer, which
     * may never fire on Folia) and forgets their throttle entry so the map only holds online players.
     */
    public void forget(Player player) {
        if (player == null) {
            return;
        }
        hide(player);
        lastShown.remove(player.getUniqueId());
    }

    /** Wraps an action so only its first call runs; later calls are no-ops. Removal may be requested from several paths. */
    static Runnable once(Runnable action) {
        AtomicBoolean ran = new AtomicBoolean();
        return () -> {
            if (ran.compareAndSet(false, true)) {
                action.run();
            }
        };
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
