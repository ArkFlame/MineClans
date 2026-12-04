package com.arkflame.mineclans.hooks;

import org.dynmap.DynmapAPI;
import com.arkflame.mineclans.enums.RelationType;
import org.dynmap.markers.AreaMarker;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerSet;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.services.LanguageService;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

public class DynmapIntegration implements Listener {
    private final static String MARKER_KEY = "mineclans.claims";
    /** Debounce window: claim bursts (for example a faction claiming a row of chunks) flush once, 2 seconds later. */
    private final static long FLUSH_DELAY_TICKS = 40L;
    private final JavaPlugin plugin;
    private final DynmapMarkerBatch batch = new DynmapMarkerBatch();
    private DynmapAPI dynmap;
    private MarkerAPI markerAPI;
    private MarkerSet factionMarkers;

    public DynmapIntegration(JavaPlugin plugin) {
        this.plugin = plugin;
        setupDynmap();
    }

    private boolean isPluginEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("dynmap");
    }

    private void setupDynmap() {
        try {
            Plugin dynmapPlugin = plugin.getServer().getPluginManager().getPlugin("dynmap");
            if (dynmapPlugin != null && dynmapPlugin.isEnabled()) {
                dynmap = (DynmapAPI) dynmapPlugin;
                markerAPI = dynmap.getMarkerAPI();
                if (markerAPI != null) {
                    // Remove existing marker set if present
                    MarkerSet existing = markerAPI.getMarkerSet(MARKER_KEY);
                    if (existing != null)
                        existing.deleteMarkerSet();

                    factionMarkers = markerAPI.createMarkerSet(MARKER_KEY, text("dynmap.marker-set"), null, false);
                    if (factionMarkers != null) {
                        plugin.getLogger().info("Dynmap integration enabled");
                        return;
                    }
                }
            }
            plugin.getLogger().warning("Dynmap integration failed during setup");
        } catch (RuntimeException | LinkageError e) {
            // LinkageError: a Dynmap build whose API differs from the compiled one must degrade, not fail onEnable.
            plugin.getLogger().log(Level.WARNING, "Failed to initialize Dynmap integration", e);
        }
        // Reset if setup fails
        dynmap = null;
        markerAPI = null;
        factionMarkers = null;
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if (event.getPlugin().getName().equalsIgnoreCase("dynmap")) {
            plugin.getLogger().info("Detected Dynmap enable, attempting setup...");
            setupDynmap();
        }
    }

    /**
     * Queues a claim marker update. Nothing touches Dynmap here: the change is coalesced and applied
     * by {@link #flush()} after a short debounce, so callers on any thread never block on Dynmap.
     */
    public void updateFactionClaim(int x, int z, String worldName, UUID factionId) {
        enqueue(markerId(x, z, worldName), DynmapMarkerBatch.Change.claim(x, z, worldName, factionId));
    }

    private static String markerId(int x, int z, String worldName) {
        return MapMarkers.claimMarkerId(x, z, worldName);
    }

    private void enqueue(String markerId, DynmapMarkerBatch.Change change) {
        if (!isDynmapEnabled()) {
            return;
        }
        if (batch.add(markerId, change)) {
            scheduleFlush();
        }
    }

    /** How a flush request is carried out. Dynmap's marker API must only be touched on the server thread. */
    enum FlushPlan {
        /** The scheduler runs the flush after the debounce delay. */
        SCHEDULE,
        /** No scheduler, but this is already the server thread, so flush now. */
        RUN_NOW,
        /** No scheduler and another thread: never call Dynmap from here. The pending changes are dropped. */
        SKIP
    }

    static FlushPlan planFlush(boolean hasScheduler, boolean onServerThread) {
        if (hasScheduler) {
            return FlushPlan.SCHEDULE;
        }
        return onServerThread ? FlushPlan.RUN_NOW : FlushPlan.SKIP;
    }

    private final AtomicBoolean skipLogged = new AtomicBoolean();

    private void scheduleFlush() {
        SchedulerProvider scheduler = plugin instanceof MineClans ? ((MineClans) plugin).getSchedulerProvider() : null;
        switch (planFlush(scheduler != null, MineClans.isServerTickThread())) {
            case SCHEDULE:
                scheduler.runTaskLater(this::flush, FLUSH_DELAY_TICKS);
                return;
            case RUN_NOW:
                flush();
                return;
            default:
                // Drain, not just skip: the batch stays "scheduled" until it is drained, so later changes would never
                // schedule a flush again.
                batch.drain();
                if (skipLogged.compareAndSet(false, true)) {
                    plugin.getLogger().warning("Dynmap marker updates were skipped: no scheduler is available and the "
                            + "change came from a non-server thread. Affected claim markers stay stale until they change again.");
                }
        }
    }

    /**
     * Applies every queued change in one pass. Runs on the main or global thread, because Dynmap's
     * marker API is not thread-safe. Claim data is read from the in-memory faction cache only.
     */
    void flush() {
        Map<String, DynmapMarkerBatch.Change> changes = batch.drain();
        if (changes.isEmpty() || !isDynmapEnabled()) {
            return;
        }
        for (Map.Entry<String, DynmapMarkerBatch.Change> entry : changes.entrySet()) {
            try {
                applyChange(entry.getKey(), entry.getValue());
            } catch (RuntimeException | LinkageError e) {
                // One bad marker must not abort the scheduled flush for every other claim in the batch.
                plugin.getLogger().log(Level.WARNING, "Dynmap marker update failed for " + entry.getKey(), e);
            }
        }
    }

    /** Dynmap was disabled: its marker set goes with it, so forget the handles instead of calling into it. */
    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin().getName().equalsIgnoreCase("dynmap")) {
            batch.clear();
            dynmap = null;
            markerAPI = null;
            factionMarkers = null;
        }
    }

    private void applyChange(String markerId, DynmapMarkerBatch.Change change) {
        Faction faction = change.remove || change.factionId == null ? null
                : MineClans.getInstance().getFactionManager().getFactionIfCached(change.factionId);
        switch (MapMarkers.claimAction(change.remove, change.factionId, faction != null)) {
            case REMOVE: {
                // Also covers an uncached owner: the old marker would still name the previous owner.
                AreaMarker marker = factionMarkers.findAreaMarker(markerId);
                if (marker != null) {
                    marker.deleteMarker();
                }
                return;
            }
            case RESTYLE_ONLY: {
                // Style-only change: recolour an existing marker and leave its owner untouched.
                AreaMarker marker = factionMarkers.findAreaMarker(markerId);
                if (marker != null) {
                    int color = relationColor(change.relation);
                    marker.setFillStyle(0.5, color);
                    marker.setLineStyle(1, 1, color);
                }
                return;
            }
            default:
                break;
        }
        String factionName = faction.getName();
        AreaMarker marker = factionMarkers.findAreaMarker(markerId);
        if (marker == null) {
            marker = createMarker(change.x, change.z, change.world, markerId, factionName);
        }
        if (marker != null) {
            // The label is the clan name as Dynmap shows it; an existing marker keeps its old label after a rename.
            syncMarkerLabel(marker, factionName);
            int color = relationColor(change.relation);
            marker.setFillStyle(0.5, color);
            marker.setLineStyle(1, 1, color);
            marker.setDescription(descriptionLine("dynmap.clan", factionName)
                    + descriptionLine("dynmap.power", faction.getPower() + "/" + faction.getMaxPower())
                    + descriptionLine("dynmap.owner", String.valueOf(
                            faction.getOwnerName(MineClans.getInstance().getFactionPlayerManager()::cachedName))));
        }
    }

    /**
     * Marker text comes from the default language's catalog (language.yml). Dynmap marker sets are shared by
     * every viewer, so no single player's language applies; the default catalog is the only correct choice.
     */
    static ConfigWrapper defaultCatalog(MineClans clans) {
        LanguageService languages = clans.getLanguages();
        return languages == null ? clans.getMessages() : languages.messages((UUID) null);
    }

    private String text(String key) {
        ConfigWrapper messages = plugin instanceof MineClans ? defaultCatalog((MineClans) plugin) : null;
        return messages == null ? key : messages.getText(key);
    }

    private String descriptionLine(String labelKey, String value) {
        return describeLine(text("dynmap.line"), text(labelKey), value);
    }

    /** Renders one HTML line of the popup; the label and value are escaped, the template is trusted. */
    static String describeLine(String template, String label, String value) {
        return template.replace("%label%", escapeHtml(label)).replace("%value%", escapeHtml(value));
    }

    /** Escapes the characters that would let a clan or player name inject markup into the popup. */
    static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            switch (character) {
                case '&': builder.append("&amp;"); break;
                case '<': builder.append("&lt;"); break;
                case '>': builder.append("&gt;"); break;
                case '"': builder.append("&quot;"); break;
                case '\'': builder.append("&#39;"); break;
                default: builder.append(character);
            }
        }
        return builder.toString();
    }

    /**
     * Colour used for a claim belonging to a faction with the given relation
     * to the viewer. Dynmap marker sets are global, so callers that need a
     * viewer-specific colour pass the relation explicitly; the default
     * {@link #updateFactionClaim(int, int, String, UUID)} keeps the neutral
     * green and matches the previous behaviour.
     */
    public static int relationColor(RelationType relation) {
        return MapMarkers.relationFill(relation);
    }

    /** Re-styles a claim marker for a viewer-relative relation. */
    public void styleFactionClaim(int x, int z, String worldName, RelationType relation) {
        enqueue(markerId(x, z, worldName), DynmapMarkerBatch.Change.style(x, z, worldName, relation));
    }

    public void updateFactionClaim(ChunkCoordinate chunk, UUID factionId) {
        updateFactionClaim(chunk.getX(), chunk.getZ(), chunk.getWorldName(), factionId);
    }

    /**
     * Makes the marker's label the given clan name. Writes only when it differs, so an unchanged marker costs no
     * Dynmap call beyond the read. Package-private so the label rule is tested without a Dynmap server.
     */
    static void syncMarkerLabel(AreaMarker marker, String clanName) {
        if (!clanName.equals(marker.getLabel())) {
            marker.setLabel(clanName, false);
        }
    }

    private AreaMarker createMarker(int chunkX, int chunkZ, String worldName, String markerId, String factionName) {
        double[] bounds = MapMarkers.chunkBounds(chunkX, chunkZ);
        double[] x = {bounds[0], bounds[2], bounds[2], bounds[0]};
        double[] z = {bounds[1], bounds[1], bounds[3], bounds[3]};

        AreaMarker marker = factionMarkers.createAreaMarker(
                markerId,
                factionName,
                false,
                worldName,
                x, z,
                false);
        marker.setCornerLocations(x, z);
        return marker;
    }

    public void removeFactionClaim(int x, int z, String worldName) {
        enqueue(markerId(x, z, worldName), DynmapMarkerBatch.Change.removal(x, z, worldName));
    }

    private boolean isDynmapEnabled() {
        if (dynmap == null || !isPluginEnabled() || markerAPI == null || factionMarkers == null) {
            return false;
        }
        return true;
    }

    /** Drops queued edits and removes the marker set. Safe to call more than once. */
    public void cleanup() {
        batch.clear();
        if (factionMarkers != null) {
            factionMarkers.deleteMarkerSet();
        }
        factionMarkers = null;
        markerAPI = null;
        dynmap = null;
    }
}