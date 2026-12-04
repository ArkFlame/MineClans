package com.arkflame.mineclans.hooks;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

/**
 * Opt-in BlueMap claim layer, the BlueMap counterpart of {@link DynmapIntegration}. It uses only reflection, so
 * MineClans has no compile-time or runtime dependency on BlueMap: when the classes are missing it logs one warning
 * and stays off. It is enabled by {@code enabled: true} in {@code bluemap.yml}; the default is off.
 *
 * <p>Claim changes are queued in a {@link DynmapMarkerBatch} and applied on the global thread after a short
 * debounce, the same flow Dynmap uses. Each world gets one marker set per map, and each clan gets its own colour
 * from {@link MapMarkers#clanFill}.
 */
public final class BlueMapIntegration {
    static final String PLUGIN_NAME = "BlueMap";
    static final String FEATURE = "bluemap";
    static final String API_CLASS = "de.bluecolored.bluemap.api.BlueMapAPI";
    static final String MARKER_SET_CLASS = "de.bluecolored.bluemap.api.markers.MarkerSet";
    static final String SHAPE_MARKER_CLASS = "de.bluecolored.bluemap.api.markers.ShapeMarker";
    static final String SHAPE_CLASS = "de.bluecolored.bluemap.api.math.Shape";
    static final String COLOR_CLASS = "de.bluecolored.bluemap.api.math.Color";
    static final String SET_LABEL = "MineClans claims";
    /** Height, in blocks, of the flat claim shape above the map surface. */
    static final float MARKER_HEIGHT = 64f;
    private static final float FILL_OPACITY = 0.5f;
    /** Debounce window, the same as Dynmap, so a row of claims flushes once. */
    private static final long FLUSH_DELAY_TICKS = 40L;

    private final JavaPlugin plugin;
    private final DynmapMarkerBatch batch = new DynmapMarkerBatch();
    private volatile boolean enabled;
    private volatile boolean closed;
    /** The BlueMapAPI instance, set once BlueMap reports that it is enabled. */
    private volatile Object api;
    private boolean warnedMissing;
    private volatile boolean warnedFailure;
    private volatile boolean warnedNoScheduler;

    public BlueMapIntegration(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Reads {@code bluemap.yml} and, when enabled, subscribes to BlueMap's enable event. Safe to call once. */
    public void start() {
        enabled = featureEnabled();
        if (!enabled) {
            return;
        }
        if (Bukkit.getPluginManager().getPlugin(PLUGIN_NAME) == null) {
            warnMissing("the BlueMap plugin is not installed");
            return;
        }
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            Method onEnable = findMethod(apiClass, "onEnable", 1);
            onEnable.invoke(null, (Consumer<Object>) this::bluemapEnabled);
        } catch (ReflectiveOperationException | RuntimeException error) {
            warnMissing("the BlueMap API could not be reached (" + error.getClass().getSimpleName() + ")");
        }
    }

    private boolean featureEnabled() {
        MineClans clans = MineClans.getInstance();
        return clans != null && clans.getConfigService() != null && clans.getConfigService().isEnabled(FEATURE);
    }

    private void bluemapEnabled(Object mapApi) {
        if (closed) {
            return;
        }
        api = mapApi;
        // BlueMap can start after the claims were loaded, so publish every claim again on the global thread.
        Runnable refresh = () -> {
            if (!closed) {
                MineClans.getInstance().getClaimedChunks().refreshDynmap();
            }
        };
        SchedulerProvider scheduler = scheduler();
        if (scheduler != null) {
            scheduler.runTask(refresh);
        } else if (MineClans.isServerTickThread()) {
            refresh.run();
        } else {
            warnNoScheduler();
        }
    }

    public void updateFactionClaim(int x, int z, String worldName, UUID factionId) {
        enqueue(MapMarkers.claimMarkerId(x, z, worldName), DynmapMarkerBatch.Change.claim(x, z, worldName, factionId));
    }

    public void updateFactionClaim(ChunkCoordinate chunk, UUID factionId) {
        updateFactionClaim(chunk.getX(), chunk.getZ(), chunk.getWorldName(), factionId);
    }

    public void removeFactionClaim(int x, int z, String worldName) {
        enqueue(MapMarkers.claimMarkerId(x, z, worldName), DynmapMarkerBatch.Change.removal(x, z, worldName));
    }

    private void enqueue(String markerId, DynmapMarkerBatch.Change change) {
        if (!enabled || closed || api == null) {
            return;
        }
        if (!batch.add(markerId, change)) {
            return;
        }
        SchedulerProvider scheduler = scheduler();
        if (scheduler != null) {
            scheduler.runTaskLater(this::flush, FLUSH_DELAY_TICKS);
            return;
        }
        // No scheduler: flush inline only on the server thread, otherwise drop the batch so it can re-arm later.
        if (noSchedulerPlan(MineClans.isServerTickThread()) == DynmapIntegration.FlushPlan.RUN_NOW) {
            flush();
        } else {
            batch.drain();
            warnNoScheduler();
        }
    }

    /** What to do with queued edits when there is no scheduler: never BlueMap calls from a non-server thread. */
    static DynmapIntegration.FlushPlan noSchedulerPlan(boolean onServerThread) {
        return DynmapIntegration.planFlush(false, onServerThread);
    }

    private void warnNoScheduler() {
        if (warnedNoScheduler) {
            return;
        }
        warnedNoScheduler = true;
        plugin.getLogger().warning("BlueMap marker updates were skipped: no scheduler is available and the change "
                + "came from a non-server thread.");
    }

    private SchedulerProvider scheduler() {
        MineClans clans = MineClans.getInstance();
        return clans == null ? null : clans.getSchedulerProvider();
    }

    /** Applies every queued change. Runs on the global or main thread, where BlueMap's marker API is used. */
    void flush() {
        Map<String, DynmapMarkerBatch.Change> changes = batch.drain();
        if (changes.isEmpty() || closed || api == null) {
            return;
        }
        for (Map.Entry<String, DynmapMarkerBatch.Change> entry : changes.entrySet()) {
            try {
                applyChange(entry.getKey(), entry.getValue());
            } catch (ReflectiveOperationException | RuntimeException error) {
                warnFailure(error);
            }
        }
    }

    private void applyChange(String markerId, DynmapMarkerBatch.Change change) throws ReflectiveOperationException {
        World world = Bukkit.getWorld(change.world);
        if (world == null) {
            return;
        }
        Optional<?> blueWorld = (Optional<?>) invoke(api, "getWorld", world);
        if (blueWorld == null || !blueWorld.isPresent()) {
            return;
        }
        String setId = MapMarkers.blueMapSetId(change.world);
        Faction faction = change.remove || change.factionId == null ? null
                : MineClans.getInstance().getFactionManager().getFactionIfCached(change.factionId);
        MapMarkers.MarkerAction action = MapMarkers.claimAction(change.remove, change.factionId, faction != null);
        if (action == MapMarkers.MarkerAction.RESTYLE_ONLY) {
            // BlueMap markers are not restyled in place: a style-only change has no owner to colour by.
            return;
        }
        for (Object map : (Collection<?>) invoke(blueWorld.get(), "getMaps")) {
            Map<String, Object> sets = mapOf(invoke(map, "getMarkerSets"));
            Object set = sets.get(setId);
            // An uncached owner removes the old marker too, so it cannot keep showing the previous owner.
            if (action == MapMarkers.MarkerAction.REMOVE) {
                if (set != null) {
                    mapOf(markersOf(set)).remove(markerId);
                }
                continue;
            }
            if (set == null) {
                set = newInstance(MARKER_SET_CLASS, new Class<?>[] {String.class}, SET_LABEL);
                sets.put(setId, set);
            }
            Object marker = claimShape(change, faction.getName());
            mapOf(markersOf(set)).put(markerId, marker);
        }
    }

    /** One flat rectangle over the chunk, coloured by clan. Built only through reflection. */
    private Object claimShape(DynmapMarkerBatch.Change change, String clanName) throws ReflectiveOperationException {
        double[] bounds = MapMarkers.chunkBounds(change.x, change.z);
        Class<?> shapeClass = Class.forName(SHAPE_CLASS);
        Object shape = shapeClass.getMethod("createRect", double.class, double.class, double.class, double.class)
                .invoke(null, bounds[0], bounds[1], bounds[2], bounds[3]);
        Object marker = newInstance(SHAPE_MARKER_CLASS, new Class<?>[] {String.class, shapeClass, float.class},
                DynmapIntegration.escapeHtml(clanName), shape, MARKER_HEIGHT);
        int fill = MapMarkers.clanFill(change.factionId);
        invoke(marker, "setFillColor", colour(fill, FILL_OPACITY));
        invoke(marker, "setLineColor", colour(fill, 1f));
        return marker;
    }

    private static Object colour(int rgb, float alpha) throws ReflectiveOperationException {
        return newInstance(COLOR_CLASS, new Class<?>[] {int.class, int.class, int.class, float.class},
                (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha);
    }

    /** Drops queued edits and removes the marker sets from every BlueMap map. Safe to call more than once. */
    public void cleanup() {
        batch.clear();
        closed = true;
        Object mapApi = api;
        api = null;
        if (mapApi == null) {
            return;
        }
        try {
            for (World world : Bukkit.getWorlds()) {
                Optional<?> blueWorld = (Optional<?>) invoke(mapApi, "getWorld", world);
                if (blueWorld == null || !blueWorld.isPresent()) {
                    continue;
                }
                String setId = MapMarkers.blueMapSetId(world.getName());
                for (Object map : (Collection<?>) invoke(blueWorld.get(), "getMaps")) {
                    mapOf(invoke(map, "getMarkerSets")).remove(setId);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            plugin.getLogger().log(Level.FINE, "Could not remove BlueMap marker sets on disable", error);
        }
    }

    private void warnMissing(String reason) {
        if (warnedMissing) {
            return;
        }
        warnedMissing = true;
        plugin.getLogger().warning("BlueMap integration is off: " + reason
                + ". Set enabled: false in bluemap.yml to silence this.");
    }

    private void warnFailure(Throwable error) {
        if (warnedFailure) {
            return;
        }
        warnedFailure = true;
        plugin.getLogger().log(Level.WARNING, "BlueMap marker update failed; later failures are not logged", error);
    }

    // ---- reflection helpers -------------------------------------------------------------------------------------

    private static Method findMethod(Class<?> type, String name, int args) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args) {
                return method;
            }
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    /**
     * Calls a public method by name. Among the overloads that accept the arguments, the one whose parameter types
     * match the argument classes most exactly wins, so the choice never depends on reflection's ordering.
     */
    static Object invoke(Object target, String name, Object... arguments) throws ReflectiveOperationException {
        Method best = null;
        int bestScore = -1;
        for (Method method : target.getClass().getMethods()) {
            if (!method.getName().equals(name) || !accepts(method.getParameterTypes(), arguments)) {
                continue;
            }
            int score = exactMatches(method.getParameterTypes(), arguments);
            if (score > bestScore) {
                best = method;
                bestScore = score;
            }
        }
        if (best == null) {
            throw new NoSuchMethodException(target.getClass().getName() + "#" + name);
        }
        return best.invoke(target, arguments);
    }

    private static int exactMatches(Class<?>[] parameters, Object[] arguments) {
        int score = 0;
        for (int i = 0; i < parameters.length; i++) {
            if (arguments[i] != null && wrap(parameters[i]) == arguments[i].getClass()) {
                score++;
            }
        }
        return score;
    }

    private static boolean accepts(Class<?>[] parameters, Object[] arguments) {
        if (parameters.length != arguments.length) {
            return false;
        }
        for (int i = 0; i < parameters.length; i++) {
            Class<?> parameter = wrap(parameters[i]);
            if (arguments[i] != null && !parameter.isInstance(arguments[i])) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == float.class) return Float.class;
        if (type == int.class) return Integer.class;
        if (type == double.class) return Double.class;
        if (type == long.class) return Long.class;
        if (type == boolean.class) return Boolean.class;
        return Object.class;
    }

    private static Object newInstance(String className, Class<?>[] types, Object... arguments)
            throws ReflectiveOperationException {
        return Class.forName(className).getConstructor(types).newInstance(arguments);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object value) {
        return (Map<String, Object>) value;
    }

    /** A MarkerSet is itself a map of markers in the BlueMap API; older builds expose it through getMarkers(). */
    private static Object markersOf(Object set) throws ReflectiveOperationException {
        return set instanceof Map ? set : invoke(set, "getMarkers");
    }
}
