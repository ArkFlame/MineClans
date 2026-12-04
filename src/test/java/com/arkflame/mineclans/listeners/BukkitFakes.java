package com.arkflame.mineclans.listeners;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;

/**
 * java.lang.reflect.Proxy stand-ins for Bukkit interfaces. Only the methods the listeners read are answered;
 * everything else returns a zero value. No server, no Mockito.
 */
final class BukkitFakes {

    private BukkitFakes() {
    }

    static Player player(UUID id, boolean op) {
        return proxy(Player.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getUniqueId":
                    return id;
                case "isOp":
                    return op;
                case "isOnline":
                    return true;
                default:
                    return objectMethod(proxy, method, args, "fake-player");
            }
        });
    }

    static Entity entity() {
        return proxy(Entity.class, (proxy, method, args) -> objectMethod(proxy, method, args, "fake-entity"));
    }

    /** One fake world for the whole run: Bukkit's Location holds its world by WeakReference, so it must stay strong. */
    private static final World WORLD = proxy(World.class, (proxy, method, args) -> {
        if ("getName".equals(method.getName())) {
            return "world";
        }
        if ("getBlockAt".equals(method.getName()) && args.length == 3) {
            return block((Integer) args[0], (Integer) args[1], (Integer) args[2], Material.AIR);
        }
        if ("getBlockAt".equals(method.getName()) && args.length == 1 && args[0] instanceof Location) {
            Location at = (Location) args[0];
            return block(at.getBlockX(), at.getBlockY(), at.getBlockZ(), Material.AIR);
        }
        return objectMethod(proxy, method, args, "fake-world");
    });

    static World world() {
        return WORLD;
    }

    /** A block at the given coordinates. {@code getRelative(BlockFace)} moves through the face's offsets. */
    static Block block(int x, int y, int z, Material type) {
        return block(x, y, z, type, null);
    }

    /** A dispenser-like block whose block data reports {@code facing}; {@code null} means no block data. */
    static Block directionalBlock(int x, int y, int z, BlockFace facing) {
        return block(x, y, z, Material.DISPENSER, facing);
    }

    /** A block state that reports {@code type} as its material, for events that carry a new state. */
    static BlockState stateOf(Material type) {
        return proxy(BlockState.class, (proxy, method, args) -> "getType".equals(method.getName())
                ? type : objectMethod(proxy, method, args, "state(" + type + ")"));
    }

    /** An inventory holder that is a block state, as hoppers and chests report it. */
    static InventoryHolder holderOf(Block block) {
        return (InventoryHolder) Proxy.newProxyInstance(BlockState.class.getClassLoader(),
                new Class<?>[] {BlockState.class, InventoryHolder.class},
                (proxy, method, args) -> "getBlock".equals(method.getName())
                        ? block : objectMethod(proxy, method, args, "holder"));
    }

    /** A proxy of {@code type} that is located at the given block coordinates in the fake world. */
    static <T> T located(Class<T> type, int x, int y, int z) {
        return proxy(type, (proxy, method, args) -> "getLocation".equals(method.getName())
                ? location(world(), x, y, z) : objectMethod(proxy, method, args, type.getSimpleName() + "@" + x));
    }

    private static Block block(int x, int y, int z, Material type, BlockFace facing) {
        return proxy(Block.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getX":
                    return x;
                case "getY":
                    return y;
                case "getZ":
                    return z;
                case "getType":
                    return type;
                case "getState":
                    return type == Material.CHEST ? containerState() : null;
                case "getBlockData":
                    return facing == null ? null : directional(facing);
                case "getRelative":
                    if (args.length == 1) {
                        BlockFace face = (BlockFace) args[0];
                        return block(x + face.getModX(), y + face.getModY(), z + face.getModZ(), Material.AIR);
                    }
                    break;
                default:
                    break;
            }
            return objectMethod(proxy, method, args, "block(" + x + "," + y + "," + z + ")");
        });
    }

    /** Block data for a directional block such as a dispenser; only {@code getFacing} is answered. */
    private static Directional directional(BlockFace facing) {
        return proxy(Directional.class, (proxy, method, args) -> "getFacing".equals(method.getName())
                ? facing : objectMethod(proxy, method, args, "directional(" + facing + ")"));
    }

    /** A block state that is an inventory holder, which is what makes a chest count as a container. */
    private static BlockState containerState() {
        return (BlockState) Proxy.newProxyInstance(BlockState.class.getClassLoader(),
                new Class<?>[] {BlockState.class, InventoryHolder.class},
                (proxy, method, args) -> objectMethod(proxy, method, args, "container"));
    }

    static Location location(World world, double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    @SuppressWarnings("unchecked")
    static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    /** Equality by identity, a stable hash code and a readable toString; zero values for everything else. */
    static Object objectMethod(Object proxy, Method method, Object[] args, String label) {
        switch (method.getName()) {
            case "equals":
                return proxy == args[0];
            case "hashCode":
                return System.identityHashCode(proxy);
            case "toString":
                return label;
            default:
                return zeroValue(method.getReturnType());
        }
    }

    static Object zeroValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0.0d;
        }
        if (type == float.class) {
            return 0.0f;
        }
        return null;
    }
}
