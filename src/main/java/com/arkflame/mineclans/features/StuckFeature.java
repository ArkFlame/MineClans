package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

/**
 * {@code /f stuck}: moves the player to the nearest safe ground within a small radius, for when they are wedged
 * inside blocks. The search only reads blocks near the player and runs on the player's own thread, so it is safe on
 * Folia. The cooldown is kept in memory, so the feature needs no database.
 */
public final class StuckFeature extends FeatureCommand {
    public static final String FEATURE = "stuck";
    static final long DEFAULT_COOLDOWN_SECONDS = 300L;
    static final int DEFAULT_RADIUS = 8;
    static final int MAX_RADIUS = 16;
    /** Vertical reach of the search above and below the player. */
    static final int VERTICAL_REACH = 12;

    /** Blocks that are never a safe place to stand on or stand in. */
    static final Set<String> HAZARDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "LAVA", "WATER", "FIRE", "SOUL_FIRE", "CACTUS", "MAGMA_BLOCK", "SWEET_BERRY_BUSH", "POWDER_SNOW")));

    /** Last successful use per player. Package-private so tests can start a player inside a cooldown. */
    final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    public StuckFeature(MineClans plugin) {
        super(plugin, FEATURE, FEATURE);
    }

    /** Test constructor: the settings and the reply go through the seam, so the plugin may be null. */
    StuckFeature(MineClans plugin, FeatureSeam seam) {
        super(plugin, seam, FEATURE, FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        long cooldownMillis = Math.max(0L,
                seam.longSetting(FEATURE, "cooldown-seconds", DEFAULT_COOLDOWN_SECONDS)) * 1000L;
        int radius = Math.max(1, Math.min(MAX_RADIUS, seam.intSetting(FEATURE, "radius", DEFAULT_RADIUS)));
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < cooldownMillis) {
            long remaining = (cooldownMillis - (now - last) + 999L) / 1000L;
            send(player, "stuck.cooldown", "%seconds%", String.valueOf(remaining));
            return;
        }
        MineClans.runForEntity(player, () -> relocate(player, radius, now, cooldownMillis));
    }

    private void relocate(Player player, int radius, long now, long cooldownMillis) {
        Location target = findSafeSpot(player.getLocation(), radius);
        if (target == null) {
            send(player, "stuck.none");
            return;
        }
        recordUse(lastUse, player.getUniqueId(), now, cooldownMillis);
        MineClans.teleport(player, target).thenAccept(ok -> {
            if (Boolean.TRUE.equals(ok)) {
                MineClans.runForEntity(player, () -> send(player, "stuck.teleported"));
            }
        });
    }

    /**
     * Records a successful use at {@code now}. Uses whose cooldown has already run out are dropped first, so the map
     * holds only players still inside a cooldown. Quit does not clear entries: that would let a relog skip the cooldown.
     */
    static void recordUse(Map<UUID, Long> uses, UUID playerId, long now, long cooldownMillis) {
        uses.values().removeIf(usedAt -> now - usedAt >= cooldownMillis);
        uses.put(playerId, now);
    }

    /**
     * Nearest standable spot around {@code origin}: a non-hazard solid block underfoot, two passable non-hazard
     * blocks above it. Horizontal distance dominates the choice, then vertical distance. Null when none is found.
     */
    static Location findSafeSpot(Location origin, int radius) {
        World world = origin.getWorld();
        if (world == null) {
            return null;
        }
        int baseY = origin.getBlockY();
        int minY = Math.max(world.getMinHeight() + 1, baseY - VERTICAL_REACH);
        int maxY = Math.min(world.getMaxHeight() - 2, baseY + VERTICAL_REACH);
        int originX = origin.getBlockX();
        int originZ = origin.getBlockZ();
        long bestCost = Long.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        boolean found = false;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                long horizontal = (long) dx * dx + (long) dz * dz;
                if (horizontal * 1000L >= bestCost) {
                    continue;
                }
                int x = originX + dx;
                int z = originZ + dz;
                for (int y = minY; y <= maxY; y++) {
                    if (!isSafe(world.getBlockAt(x, y, z).getType(), world.getBlockAt(x, y + 1, z).getType(),
                            world.getBlockAt(x, y - 1, z).getType())) {
                        continue;
                    }
                    long cost = horizontal * 1000L + Math.abs(y - baseY);
                    if (cost < bestCost) {
                        bestCost = cost;
                        bestX = x;
                        bestY = y;
                        bestZ = z;
                        found = true;
                    }
                }
            }
        }
        if (!found) {
            return null;
        }
        return new Location(world, bestX + 0.5, bestY, bestZ + 0.5, origin.getYaw(), origin.getPitch());
    }

    /** Pure decision over the three block types: feet and head passable, floor solid, no hazard in any of them. */
    static boolean isSafe(Material feet, Material head, Material floor) {
        return passable(feet) && passable(head) && standable(floor);
    }

    private static boolean passable(Material type) {
        return !type.isSolid() && !HAZARDS.contains(type.name());
    }

    private static boolean standable(Material type) {
        return type.isSolid() && !HAZARDS.contains(type.name());
    }
}
