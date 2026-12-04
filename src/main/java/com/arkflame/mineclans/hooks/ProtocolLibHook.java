package com.arkflame.mineclans.hooks;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.WrappedBlockData;

/**
 * ProtocolLibHook sends fake blocks using ProtocolLib.
 */
public class ProtocolLibHook {
    private final boolean enabled;
    private final ProtocolManager protocolManager;

    private final Map<UUID, CachedBeacon> beaconCache = new ConcurrentHashMap<>();

    public ProtocolLibHook(Plugin plugin) {
        if (Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) {
            this.enabled = true;
            this.protocolManager = ProtocolLibrary.getProtocolManager();
            Bukkit.getLogger().info("[ProtocolLibHook] ProtocolLib detected. Fake-beacon functionality is enabled.");
        } else {
            this.enabled = false;
            this.protocolManager = null;
            Bukkit.getLogger()
                    .warning("[ProtocolLibHook] ProtocolLib not found. Fake-beacon functionality is disabled.");
        }
    }

    public void updateFakeBeacon(Player player, Location center) {
        if (!enabled || protocolManager == null || player == null || center == null)
            return;

        // Too far away
        if (!player.getWorld().equals(center.getWorld()) || player.getLocation().distance(center) > 128) {
            return;
        }

        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();

        // 1. Send the beacon one block below the center
        Location beaconLoc = new Location(center.getWorld(), cx, cy - 1, cz);
        sendBlockChange(player, beaconLoc, Material.BEACON);

        // 2. Send the 3x3 iron base two blocks below the center
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Location baseLoc = new Location(center.getWorld(), cx + dx, cy - 2, cz + dz);
                sendBlockChange(player, baseLoc, Material.IRON_BLOCK);
            }
        }
    }

    public void showFakeBeacon(Player player, Location center) {
        if (!enabled || protocolManager == null)
            return;

        // Too far away
        Location loc = player.getLocation();
        if (!loc.getWorld().equals(center.getWorld()) || loc.distance(center) > 128) {
            return;
        }

        UUID uuid = player.getUniqueId();
        if (beaconCache.containsKey(uuid)) {
            removeFakeBeacon(player);
        }

        CachedBeacon cache = new CachedBeacon();
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();

        // 1. Cache and send the beacon one block below the center
        Location beaconLoc = new Location(center.getWorld(), cx, cy - 1, cz);
        cache.storeOriginal(beaconLoc);
        sendBlockChange(player, beaconLoc, Material.BEACON);

        // 2. Cache and send the 3x3 iron base two blocks below the center
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Location baseLoc = new Location(center.getWorld(), cx + dx, cy - 2, cz + dz);
                cache.storeOriginal(baseLoc);
                sendBlockChange(player, baseLoc, Material.IRON_BLOCK);
            }
        }

        beaconCache.put(uuid, cache);
    }

    public void removeFakeBeacon(Player player) {
        if (!enabled || protocolManager == null)
            return;

        UUID uuid = player.getUniqueId();
        CachedBeacon cache = beaconCache.remove(uuid);
        if (cache != null) {
            cache.restoreAll(player);
        }
    }

    private void sendBlockChange(Player player, Location loc, Material mat) {
        if (!enabled || protocolManager == null)
            return;

        try {
            PacketContainer packet = protocolManager.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            BlockPosition position = new BlockPosition(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());

            packet.getBlockPositionModifier().write(0, position);
            packet.getBlockData().write(0, WrappedBlockData.createData(mat));
            protocolManager.sendServerPacket(player, packet);
        } catch (RuntimeException | LinkageError e) {
            // A ProtocolLib build that differs from the compiled API, or a packet error, must not escape into
            // the move or interact event that asked for the beacon.
            Bukkit.getLogger().severe("[ProtocolLibHook] Failed to send block change packet: " + e.getMessage());
        }
    }

    private class CachedBeacon {
        private final Collection<Location> originalLocations = new HashSet<>();

        public void storeOriginal(Location loc) {
            originalLocations.add(loc);
        }

        public void restoreAll(Player player) {
            for (Location loc : originalLocations) {
                World world = loc.getWorld();
                if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                    // An unloaded chunk is skipped, not the rest of the beacon: the other cells still need restoring.
                    continue;
                }
                sendBlockChange(player, loc.getBlock());
            }
        }
    }

    public void cleanup() {
        if (enabled && protocolManager != null) {
            for (UUID uuid : new HashSet<>(beaconCache.keySet())) {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null) {
                    removeFakeBeacon(player);
                } else {
                    // The client is gone, but the cached blocks still need to be
                    // dropped so the cache cannot keep stale entries.
                    beaconCache.remove(uuid);
                }
            }
        }
        beaconCache.clear();
    }

    public void sendBlockChange(Player player, Block block) {
        if (!enabled || protocolManager == null || player == null || block == null)
            return;
        try {
            PacketContainer packet = protocolManager.createPacket(PacketType.Play.Server.BLOCK_CHANGE);
            BlockPosition position = new BlockPosition(block.getX(), block.getY(), block.getZ());
            packet.getBlockPositionModifier().write(0, position);
            packet.getBlockData().write(0, blockDataOf(block));
            protocolManager.sendServerPacket(player, packet);
        } catch (RuntimeException | LinkageError e) {
            Bukkit.getLogger().severe("[ProtocolLibHook] Failed to restore block: " + e.getMessage());
        }
    }

    /**
     * Block state for a restore packet. Pre-BlockData servers (1.12 and older) need the numeric data value;
     * modern servers never call the deprecated Block.getData(), and use the BlockData overload when this
     * ProtocolLib build has one.
     */
    static WrappedBlockData blockDataOf(Block block) {
        if (LEGACY_BLOCK_DATA) {
            return WrappedBlockData.createData(block.getType(), block.getData());
        }
        if (CREATE_FROM_BLOCK_DATA != null) {
            try {
                return (WrappedBlockData) CREATE_FROM_BLOCK_DATA.invoke(null, block.getBlockData());
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // This ProtocolLib build rejected the BlockData overload: fall through to the material form.
            }
        }
        return WrappedBlockData.createData(block.getType());
    }

    /** True when the server predates org.bukkit.block.data.BlockData (1.12 and older). */
    static boolean legacyBlockData(boolean blockDataApiPresent) {
        return !blockDataApiPresent;
    }

    static boolean hasClass(String name) {
        try {
            Class.forName(name, false, ProtocolLibHook.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static final boolean LEGACY_BLOCK_DATA = legacyBlockData(hasClass("org.bukkit.block.data.BlockData"));

    private static final java.lang.reflect.Method CREATE_FROM_BLOCK_DATA = findCreateFromBlockData();

    private static java.lang.reflect.Method findCreateFromBlockData() {
        if (LEGACY_BLOCK_DATA) {
            return null;
        }
        try {
            return WrappedBlockData.class.getMethod("createData", org.bukkit.block.data.BlockData.class);
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }
}