package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;

public final class WarpsFeature extends FeatureCommand {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,16}");

    public WarpsFeature(MineClans plugin) {
        super(plugin, "warp", "warps");
    }

    static String normalize(String name) {
        return NAME.matcher(name).matches() ? name.toLowerCase(Locale.ROOT) : null;
    }

    /** Most warps one clan may hold. The limit message says 16, so change both together. */
    static final int MAX_WARPS = 16;

    /**
     * True when a warp may be saved: a clan below the limit may add one, and a clan at the limit may still
     * overwrite a warp it already has.
     */
    static boolean mayStore(int existingWarps, boolean keyAlreadyExists) {
        return keyAlreadyExists || existingWarps < MAX_WARPS;
    }

    private boolean owns(UUID faction, LocationData location) {
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(location);
        return claim != null && faction.equals(claim.getFactionId());
    }

    @Override
    public void execute(Player player, String[] args) {
        String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("list") && args.length <= 1) {
            Faction own = faction(player, false);
            if (own != null) {
                query(player, () -> dao().getFeatures(own.getId(), feature), values -> {
                    if (stillMember(player, own.getId())) {
                        send(player, values.isEmpty() ? "warps.empty" : "warps.list",
                                "%names%", String.join(", ", values.keySet()));
                    }
                });
            }
            return;
        }
        if (args.length != 2 || !Arrays.asList("set", "delete", "go").contains(action)) {
            send(player, "warps.usage");
            return;
        }
        String key = normalize(args[1]);
        if (key == null) {
            send(player, "warps.invalid");
            return;
        }
        boolean edit = !action.equals("go");
        Faction own = faction(player, edit);
        if (own == null) {
            return;
        }
        if (plugin.getConfigService().isEnabled("roles")
                && !plugin.getRolesService().allows(own, member(player).getRank(), "warp")) {
            send(player, "warps.no-permission");
            return;
        }
        UUID id = own.getId();
        if (action.equals("set")) {
            LocationData location = new LocationData(player.getLocation(), MineClans.getServerId());
            if (!owns(id, location) || location.getWorldName().indexOf(',') >= 0
                    || location.getServerName().indexOf(',') >= 0) {
                send(player, "warps.own-land");
                return;
            }
            String value = LocationUtil.locationDataToString(location);
            guardedWrite(player, id, () -> {
                Map<String, String> warps = dao().getFeatures(id, feature);
                if (!mayStore(warps.size(), warps.containsKey(key))) {
                    return false;
                }
                dao().setFeature(id, feature, key, value);
                return true;
            }, saved -> send(player, saved ? "warps.saved" : "warps.limit", "%warp%", key));
        } else if (action.equals("delete")) {
            guardedWrite(player, id, () -> dao().setFeature(id, feature, key, null),
                    removed -> send(player, removed ? "warps.deleted" : "warps.missing", "%warp%", key));
        } else {
            query(player, () -> dao().getFeatures(id, feature).get(key), value -> {
                if (!stillMember(player, id)) {
                    return;
                }
                if (value == null) {
                    send(player, "warps.missing", "%warp%", key);
                    return;
                }
                LocationData data = LocationUtil.parseLocationData(value);
                if (destination(id, data) == null) {
                    send(player, "warps.unavailable", "%warp%", key);
                    return;
                }
                int warmup = plugin.getCfg().getInt("home.warmup", 10);
                send(player, "warps.warmup", "%seconds%", Integer.toString(warmup));
                plugin.getTeleportScheduler().scheduleAction(player, warmup,
                        () -> query(player, () -> value.equals(dao().getFeatures(id, feature).get(key)),
                                unchanged -> teleport(player, id, key, unchanged ? data : null)));
            });
        }
    }

    private boolean stillMember(Player player, UUID id) {
        FactionPlayer current = member(player);
        Faction faction = current == null ? null : current.getFaction();
        return faction != null && id.equals(faction.getId());
    }

    private Location destination(UUID id, LocationData data) {
        return data != null && MineClans.getServerId().equals(data.getServerName()) && owns(id, data)
                ? data.getLocation() : null;
    }

    private void teleport(Player player, UUID id, String key, LocationData data) {
        if (!stillMember(player, id)) {
            return;
        }
        Location destination = destination(id, data);
        if (destination == null) {
            send(player, "warps.unavailable", "%warp%", key);
            return;
        }
        MineClans.teleport(player, destination).whenComplete((arrived, error) ->
                MineClans.runForEntity(player, () -> send(player,
                        error == null && Boolean.TRUE.equals(arrived) ? "warps.arrived" : "warps.unavailable",
                        "%warp%", key)));
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        return args.length == 1 ? Arrays.asList("list", "go", "set", "delete") : Collections.emptyList();
    }
}
