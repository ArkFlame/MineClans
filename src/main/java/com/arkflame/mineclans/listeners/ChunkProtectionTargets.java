package com.arkflame.mineclans.listeners;

import java.lang.reflect.Method;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Stateless classification of the blocks, entities and inventories a protection event names. Pure lookups with no
 * configuration, shared by {@link ChunkProtectionListener} handlers.
 */
final class ChunkProtectionTargets {

    private ChunkProtectionTargets() {
    }

    /** True when the block is a container (chest, barrel, hopper, furnace, shulker box and similar). */
    static boolean isContainer(Block block) {
        return block.getState() instanceof InventoryHolder;
    }

    /** The player behind a damage source: the player itself or a projectile's player shooter. */
    static Player playerSource(Entity entity) {
        if (entity instanceof Player) {
            return (Player) entity;
        }
        if (entity instanceof Projectile && ((Projectile) entity).getShooter() instanceof Player) {
            return (Player) ((Projectile) entity).getShooter();
        }
        return null;
    }

    /** Block behind an inventory, used for hopper and dispenser transfers. Null when unknown. */
    static Block blockOf(Inventory inventory) {
        InventoryHolder holder = inventory == null ? null : inventory.getHolder();
        if (holder instanceof BlockState) {
            return ((BlockState) holder).getBlock();
        }
        if (holder instanceof DoubleChest) {
            Location location = ((DoubleChest) holder).getLocation();
            return location == null ? null : location.getBlock();
        }
        if (holder instanceof Entity) {
            return ((Entity) holder).getLocation().getBlock();
        }
        return null;
    }

    static ProtectionRules.MobKind mobKind(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            return ProtectionRules.MobKind.NON_LIVING;
        }
        if (entity instanceof ArmorStand) {
            return ProtectionRules.MobKind.ARMOR_STAND;
        }
        return entity instanceof Animals ? ProtectionRules.MobKind.ANIMAL : ProtectionRules.MobKind.OTHER_LIVING;
    }

    /** org.bukkit.block.data.Directional and Block#getBlockData are 1.13+. Looked up reflectively so 1.8 never links them. */
    private static final Class<?> MODERN_DIRECTIONAL = optionalClass("org.bukkit.block.data.Directional");
    private static final Method MODERN_BLOCK_DATA = optionalMethod(Block.class, "getBlockData");
    private static final Method MODERN_FACING = MODERN_DIRECTIONAL == null ? null
            : optionalMethod(MODERN_DIRECTIONAL, "getFacing");

    /**
     * Facing of a dispenser or dropper, or null when the block is not directional. 1.13+ reads the block data; 1.8
     * falls back to the legacy material data, which is the only directional API that exists there.
     */
    static BlockFace dispenserFacing(Block dispenser) {
        if (MODERN_BLOCK_DATA != null && MODERN_FACING != null) {
            try {
                Object data = MODERN_BLOCK_DATA.invoke(dispenser);
                if (!MODERN_DIRECTIONAL.isInstance(data)) {
                    return null;
                }
                return (BlockFace) MODERN_FACING.invoke(data);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        org.bukkit.material.MaterialData data = dispenser.getState().getData();
        return data instanceof org.bukkit.material.Directional
                ? ((org.bukkit.material.Directional) data).getFacing()
                : null;
    }

    private static Class<?> optionalClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    private static Method optionalMethod(Class<?> owner, String name) {
        try {
            return owner.getMethod(name);
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }
}
