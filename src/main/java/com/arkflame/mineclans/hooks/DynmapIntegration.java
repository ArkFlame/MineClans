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
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

public class DynmapIntegration implements Listener {
    private final static int MARKER_FILL_COLOR = 0x00FF00;
    private final static int MARKER_LINE_COLOR = 0x00AA00;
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
        } catch (Exception e) {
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
        return "faction_" + x + "_" + z + "_" + worldName;
    }

    private void enqueue(String markerId, DynmapMarkerBatch.Change change) {
        if (!isDynmapEnabled()) {
            return;
        }
        if (batch.add(markerId, change)) {
            scheduleFlush();
        }
    }

    private void scheduleFlush() {
        SchedulerProvider scheduler = plugin instanceof MineClans ? ((MineClans) plugin).getSchedulerProvider() : null;
        if (scheduler == null) {
            flush();
            return;
        }
        scheduler.runTaskLater(this::flush, FLUSH_DELAY_TICKS);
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
            applyChange(entry.getKey(), entry.getValue());
        }
    }

    private void applyChange(String markerId, DynmapMarkerBatch.Change change) {
        if (change.remove) {
            AreaMarker marker = factionMarkers.findAreaMarker(markerId);
            if (marker != null) {
                marker.deleteMarker();
            }
            return;
        }
        if (change.factionId == null) {
            // Style-only change: recolour an existing marker and leave its owner untouched.
            AreaMarker marker = factionMarkers.findAreaMarker(markerId);
            if (marker != null) {
                int color = relationColor(change.relation);
                marker.setFillStyle(0.5, color);
                marker.setLineStyle(1, 1, color);
            }
            return;
        }
        Faction faction = MineClans.getInstance().getFactionManager().getFactionIfCached(change.factionId);
        if (faction == null) {
            return;
        }
        String factionName = faction.getName();
        AreaMarker marker = factionMarkers.findAreaMarker(markerId);
        if (marker == null) {
            marker = createMarker(change.x, change.z, change.world, markerId, factionName);
        }
        if (marker != null) {
            int color = relationColor(change.relation);
            marker.setFillStyle(0.5, color);
            marker.setLineStyle(1, 1, color);
            marker.setDescription(descriptionLine("dynmap.clan", factionName)
                    + descriptionLine("dynmap.power", faction.getPower() + "/" + faction.getMaxPower())
                    + descriptionLine("dynmap.owner", String.valueOf(faction.getOwnerName())));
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
        if (relation == null) {
            return MARKER_FILL_COLOR;
        }
        switch (relation) {
            case ALLY:
                return 0x33CCFF;
            case ENEMY:
                return 0xCC3333;
            case SAME_FACTION:
                return 0x33CC33;
            case NEUTRAL:
            default:
                return MARKER_FILL_COLOR;
        }
    }

    /** Re-styles a claim marker for a viewer-relative relation. */
    public void styleFactionClaim(int x, int z, String worldName, RelationType relation) {
        enqueue(markerId(x, z, worldName), DynmapMarkerBatch.Change.style(x, z, worldName, relation));
    }

    public void updateFactionClaim(ChunkCoordinate chunk, UUID factionId) {
        updateFactionClaim(chunk.getX(), chunk.getZ(), chunk.getWorldName(), factionId);
    }

    private AreaMarker createMarker(int chunkX, int chunkZ, String worldName, String markerId, String factionName) {
        double[] x = new double[4];
        double[] z = new double[4];
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;

        x[0] = baseX;
        z[0] = baseZ;
        x[1] = baseX + 16;
        z[1] = baseZ;
        x[2] = baseX + 16;
        z[2] = baseZ + 16;
        x[3] = baseX;
        z[3] = baseZ + 16;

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