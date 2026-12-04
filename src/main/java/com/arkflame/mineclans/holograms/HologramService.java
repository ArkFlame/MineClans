package com.arkflame.mineclans.holograms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.logging.Level;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimReleaseListener;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.utils.NumberUtil;

/** Selects the first supported soft-linked hologram provider. */
public final class HologramService implements ClaimReleaseListener, ViewerHolograms {
    /** The one live hologram per viewer, with what it describes so claim releases can find it. */
    private final Map<UUID, Shown> active = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastShown = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private final SchedulerProvider scheduler;
    private HologramBackend backend;
    private boolean showOnClaimEnter;
    private double heightOffset;
    private double maxVerticalDistance;
    private double maxHorizontalDistance;
    private long durationTicks;
    private long throttleMillis;
    /** Lines set by the server owner in holograms.yml; null when the file has no {@code lines} key. */
    private List<String> customLines;

    public HologramService(Plugin plugin, SchedulerProvider scheduler) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        reload();
    }

    /**
     * Test seam: a service with a given backend and no holograms.yml read, so quit, world-change and throttle
     * behaviour can run without a server. Timers last 100 ticks and the claim throttle is one second.
     */
    HologramService(Plugin plugin, SchedulerProvider scheduler, HologramBackend backend, List<String> customLines) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        this.backend = backend;
        this.customLines = customLines;
        this.durationTicks = 100L;
        this.throttleMillis = 1000L;
    }

    /** Number of viewers with a live hologram. Tests use it to check that quit leaves nothing behind. */
    int activeCount() {
        return active.size();
    }

    /** Number of viewers with a claim-throttle entry. Tests use it to check that quit leaves nothing behind. */
    int throttledCount() {
        return lastShown.size();
    }

    /** Re-reads holograms.yml, rebuilding the backend and display settings. */
    public synchronized void reload() {
        removeActive();
        lastShown.clear();
        ConfigurationSection config = new ConfigWrapper(plugin, "holograms.yml").saveDefault().load().getConfig();
        Display display = parse(config, Collections.<String>emptyList());
        backend = display.enabled ? selectBackend() : null;
        showOnClaimEnter = backend != null && display.showOnClaimEnter;
        heightOffset = display.heightOffset;
        maxVerticalDistance = display.maxVerticalDistance;
        maxHorizontalDistance = display.maxHorizontalDistance;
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
        List<String> templates;
        if (!enabled) {
            templates = Collections.emptyList();
        } else if (config.contains("lines")) {
            templates = config.getStringList("lines");
        } else {
            templates = defaultLines;
        }
        return new Display(enabled, enabled && config.getBoolean("show-on-claim-enter", false),
                finiteOr(config.getDouble("height-offset", 1.0), 1.0),
                nonNegativeOr(config.getDouble("max-vertical-distance", 6.0), 6.0),
                nonNegativeOr(config.getDouble("max-horizontal-distance", 12.0), 12.0),
                Math.max(1, config.getLong("duration-ticks", 100)),
                Math.max(0, config.getLong("throttle-seconds", 5)), templates);
    }

    private static double finiteOr(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
    }

    private static double nonNegativeOr(double value, double fallback) {
        return Double.isFinite(value) && value >= 0 ? value : fallback;
    }

    public static final class Display {
        public final boolean enabled;
        public final boolean showOnClaimEnter;
        /** Blocks above the viewer's eye level where the hologram is centred. */
        public final double heightOffset;
        /** Largest allowed distance between the hologram and the viewer's eye, vertically. */
        public final double maxVerticalDistance;
        /** Largest allowed distance from the viewer to the hologram, horizontally. */
        public final double maxHorizontalDistance;
        public final long durationTicks;
        public final long throttleTicks;
        public final List<String> templates;

        Display(boolean enabled, boolean showOnClaimEnter, double heightOffset, double maxVerticalDistance,
                double maxHorizontalDistance, long durationTicks, long throttleTicks, List<String> templates) {
            this.enabled = enabled;
            this.showOnClaimEnter = showOnClaimEnter;
            this.heightOffset = heightOffset;
            this.maxVerticalDistance = maxVerticalDistance;
            this.maxHorizontalDistance = maxHorizontalDistance;
            this.durationTicks = durationTicks;
            this.throttleTicks = throttleTicks;
            this.templates = templates;
        }
    }

    /** The claim a shown hologram describes: the viewer's chunk and the clan that owned it when shown. */
    static final class Claim {
        final UUID factionId;
        final String world;
        final int chunkX;
        final int chunkZ;

        Claim(UUID factionId, String world, int chunkX, int chunkZ) {
            this.factionId = factionId;
            this.world = world;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }

        boolean isChunk(ChunkCoordinate chunk) {
            return factionId.equals(chunk.getFactionId()) && world.equals(chunk.getWorldName())
                    && chunkX == chunk.getX() && chunkZ == chunk.getZ();
        }
    }

    /** A hologram currently displayed for one viewer. */
    private static final class Shown {
        final Player viewer;
        final Claim claim;
        final Runnable cleanup;

        Shown(Player viewer, Claim claim, Runnable cleanup) {
            this.viewer = viewer;
            this.claim = claim;
            this.cleanup = cleanup;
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
        // A player who has left must not get a throttle entry: quit already forgot them, and nothing would remove it.
        if (!player.isOnline()) {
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
        Location target = placement(player);
        Function<UUID, String> knownNames = plugin instanceof MineClans
                ? ((MineClans) plugin).getFactionPlayerManager()::cachedName
                : id -> null;
        List<String> lines = format(templates, faction, labels(viewer), knownNames);
        Location feet = player.getLocation();
        Claim claim = new Claim(faction.getId(), player.getWorld().getName(), feet.getBlockX() >> 4,
                feet.getBlockZ() >> 4);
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
                        spawn(player, target, lines, claim);
                    }
                });
            } else {
                spawn(player, target, lines, claim);
            }
        };
        if (scheduler.isOwnedByCurrentRegion(target)) {
            checkLocation.run();
        } else {
            scheduler.runTaskForLocation(target, checkLocation);
        }
    }

    boolean claimThrottle(Player player) {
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

    /**
     * Centre of the player's chunk at eye level plus the configured height offset, pulled toward the viewer when the
     * centre is too far away. Runs on the viewer's thread, so it reads only the viewer's own location.
     */
    private Location placement(Player player) {
        Location feet = player.getLocation();
        double eyeY = player.getEyeLocation().getY();
        HologramPlacement.Point point = HologramPlacement.compute(feet.getX(), eyeY, feet.getZ(),
                feet.getBlockX(), feet.getBlockZ(), heightOffset, maxVerticalDistance, maxHorizontalDistance);
        return new Location(feet.getWorld(), point.x, point.y, point.z);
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

    /**
     * Owner name comes from {@code knownNames} (the clan player cache), never from Bukkit: this runs on the player's
     * own thread, where an offline UUID lookup can block on a profile fetch.
     */
    static List<String> format(List<String> templates, Faction faction, Labels labels,
            Function<UUID, String> knownNames) {
        String known = faction.getOwnerName(knownNames);
        String owner = known == null ? labels.unknownOwner : known;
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

    void spawn(Player player, Location target, List<String> lines, Claim claim) {
        UUID playerId = player.getUniqueId();
        try {
            HologramBackend.Removal removal = backend.show(player, target, lines);
            Shown[] holder = new Shown[1];
            // Removal can be requested by the timer, the viewer's retirement (quit on Folia), a
            // world change, a replacement, a claim release or reload. Only the first request runs the removal.
            Runnable cleanup = once(() -> {
                active.remove(playerId, holder[0]);
                try {
                    removal.run();
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
                }
            });
            Shown shown = new Shown(player, claim, cleanup);
            holder[0] = shown;
            Shown previous = active.put(playerId, shown);
            if (previous != null && previous != shown) {
                previous.cleanup.run();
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
    @Override
    public void hide(Player player) {
        if (player == null) {
            return;
        }
        Shown shown = active.remove(player.getUniqueId());
        if (shown != null) {
            try {
                shown.cleanup.run();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
            }
        }
    }

    /**
     * Called when a player leaves the server: removes their hologram now (not after the timer, which
     * may never fire on Folia) and forgets their throttle entry so the map only holds online players.
     */
    @Override
    public void forget(Player player) {
        if (player == null) {
            return;
        }
        hide(player);
        lastShown.remove(player.getUniqueId());
    }

    /**
     * Rebuilds the live hologram of every viewer who is looking at {@code clan}, so a rename shows at once. The
     * viewer's throttle entry is dropped first so the rebuild is not refused. Each rebuild runs on the viewer's thread.
     */
    public void refreshClan(Faction clan) {
        if (clan == null || clan.getId() == null) {
            return;
        }
        for (Shown shown : new ArrayList<>(active.values())) {
            if (!clan.getId().equals(shown.claim.factionId)) {
                continue;
            }
            Player viewer = shown.viewer;
            scheduler.runTaskForEntity(viewer, () -> {
                hide(viewer);
                lastShown.remove(viewer.getUniqueId());
                show(viewer, clan);
            });
        }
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
        for (Map.Entry<UUID, Shown> entry : new ArrayList<>(active.entrySet())) {
            active.remove(entry.getKey(), entry.getValue());
            try {
                entry.getValue().cleanup.run();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not remove faction hologram", error);
            }
        }
    }

    /** A chunk was unclaimed: every hologram describing that chunk, for any viewer, is removed. */
    @Override
    public void chunkReleased(ChunkCoordinate chunk) {
        removeWhere(shown -> shown.claim.isChunk(chunk));
    }

    /** A clan lost its land or was disbanded: every hologram for that clan, for any viewer, is removed. */
    @Override
    public void clanReleased(UUID factionId) {
        removeWhere(shown -> shown.claim.factionId.equals(factionId));
    }

    /**
     * Event-driven, not per tick: only holograms currently on screen are looked at, and each one is removed on its
     * viewer's own thread (entity scheduler on Folia). The viewer's cleanup is once-guarded, so overlapping releases
     * or a timer firing at the same moment remove it only once.
     */
    private void removeWhere(Predicate<Shown> matches) {
        for (Shown shown : active.values()) {
            if (!matches.test(shown)) {
                continue;
            }
            Runnable cleanup = shown.cleanup;
            Runnable onViewer = () -> {
                try {
                    cleanup.run();
                } catch (RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING, "Could not remove clan hologram", error);
                }
            };
            if (scheduler.runTaskForEntity(shown.viewer, onViewer, onViewer, 0L) == null) {
                // The viewer's entity is gone, so the hologram is already retired; remove it here.
                onViewer.run();
            }
        }
    }

    @FunctionalInterface
    private interface BackendFactory {
        HologramBackend create(ClassLoader loader) throws ReflectiveOperationException;
    }
}
