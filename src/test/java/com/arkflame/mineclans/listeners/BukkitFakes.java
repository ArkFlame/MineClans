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

    static World world() {
        return proxy(World.class, (proxy, method, args) -> {
            if ("getName".equals(method.getName())) {
                return "world";
            }
            return objectMethod(proxy, method, args, "fake-world");
        });
    }

    /** A block at the given coordinates. {@code getRelative(BlockFace)} moves through the face's offsets. */
    static Block block(int x, int y, int z, Material type) {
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
