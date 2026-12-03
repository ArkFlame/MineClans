package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * ASCII claim map: renders the chunks around the player with relation colors
 * and a compass. Reads only the in-memory claim cache, so it is safe to run on
 * the region thread.
 */
public final class MapFeature extends FeatureCommand {
    private static final char[] COMPASS = {'S', 'W', 'N', 'E'};

    public MapFeature(MineClans plugin) {
        super(plugin, "map", "map");
    }

    static int size(int configured) {
        int value = Math.max(3, Math.min(31, configured));
        return value % 2 == 0 ? value + 1 : value;
    }

    public static String compass(double yaw) {
        int index = (int) Math.round(((yaw % 360) + 360) % 360 / 90.0) % 4;
        return String.valueOf(COMPASS[index]);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission("mineclans.map")) {
            send(player, "no-permission");
            return;
        }
        if (args.length > 0) {
            send(player, "map.usage");
            return;
        }
        int range = size(plugin.getConfigService().get("map", "size") instanceof Number
                ? ((Number) plugin.getConfigService().get("map", "size")).intValue()
                : 11);
        Location location = player.getLocation();
        int centerX = location.getBlockX() >> 4;
        int centerZ = location.getBlockZ() >> 4;
        String world = location.getWorld().getName();
        FactionPlayer member = member(player);
        Faction own = member == null ? null : member.getFaction();
        int half = range / 2;
        StringBuilder map = new StringBuilder();
        map.append(plugin.getMessages(player).getText("features.map.header",
                "%compass%", compass(location.getYaw()),
                "%world%", world,
                "%x%", String.valueOf(centerX),
                "%z%", String.valueOf(centerZ)));
        for (int dz = -half; dz <= half; dz++) {
            map.append('\n');
            for (int dx = -half; dx <= half; dx++) {
                map.append(cell(player, own, centerX + dx, centerZ + dz, world, dx == 0 && dz == 0));
            }
        }
        String legend = plugin.getMessages(player).getText("features.map.legend");
        map.append('\n').append(legend);
        player.sendMessage(map.toString());
    }

    private String cell(Player player, Faction own, int chunkX, int chunkZ, String world, boolean center) {
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(chunkX, chunkZ, world);
        if (claim == null) {
            return center ? plugin.getMessages(player).getText("features.map.you")
                    : plugin.getMessages(player).getText("features.map.wilderness");
        }
        if (center && (own == null || !own.getId().equals(claim.getFactionId()))) {
            return plugin.getMessages(player).getText("features.map.you");
        }
        Faction owner = plugin.getFactionManager().getFactionIfCached(claim.getFactionId());
        RelationType relation;
        if (own != null && own.getId().equals(claim.getFactionId())) {
            relation = RelationType.SAME_FACTION;
        } else if (own != null) {
            relation = plugin.getFactionManager().getEffectiveRelation(own, owner);
        } else {
            relation = RelationType.NEUTRAL;
        }
        return plugin.getMessages(player).getText("features.map.claim",
                "%color%", color(relation), "%name%", owner != null ? owner.getName() : "");
    }

    private String color(RelationType relation) {
        switch (relation) {
            case ALLY:
                return "&b";
            case TRUCE:
                return "&6";
            case ENEMY:
                return "&c";
            case SAME_FACTION:
                return "&a";
            default:
                return "&e";
        }
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        return Collections.emptyList();
    }
}
