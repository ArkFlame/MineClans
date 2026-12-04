package com.arkflame.mineclans.listeners;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;

/**
 * Ownership decisions for actions that have no player actor: pistons, fluids, fire, explosions, dispensers, hoppers and
 * mobs changing blocks. {@link ChunkProtectionListener} owns the Bukkit event handlers and their cancel calls; this
 * class answers only "may this move or change between these owners", from the cached claim map and the current
 * toggles. It never cancels anything and never touches the server.
 */
final class ChunkProtectionPhysics {

    private final ChunkProtectionListener.Claims claims;
    private final Supplier<ProtectionSettings> settings;

    ChunkProtectionPhysics(ChunkProtectionListener.Claims claims, Supplier<ProtectionSettings> settings) {
        this.claims = claims;
        this.settings = settings;
    }

    /** Owning faction of the chunk holding the block, or null when unclaimed. Cache only. */
    UUID ownerOf(Block block) {
        return block == null ? null : claims.ownerOf(block);
    }

    /**
     * True when the piston, its head cell or any moved block crosses into a cell owned by another clan.
     * {@code headFace} points from the piston to its head cell; {@code moveFace} is the way the moved blocks travel.
     */
    boolean pistonBlocked(Block piston, BlockFace headFace, List<Block> moved, BlockFace moveFace) {
        List<UUID> movedOwners = new ArrayList<>(moved.size());
        List<UUID> destinationOwners = new ArrayList<>(moved.size());
        for (Block block : moved) {
            movedOwners.add(ownerOf(block));
            destinationOwners.add(ownerOf(block.getRelative(moveFace)));
        }
        return ProtectionRules.pistonBlocked(settings.get().protectPistons, ownerOf(piston),
                ownerOf(piston.getRelative(headFace)), movedOwners, destinationOwners);
    }

    /** Fluids may not flow from one owner's land into another owner's claim. Flowing out into the wilderness is allowed. */
    boolean fluidBlocked(Block from, Block to) {
        return ProtectionRules.fluidBlocked(settings.get().protectFluids, ownerOf(from), ownerOf(to));
    }

    /** Fire spreading or burning inside a claimed cell, when the {@code fire} switch is on. */
    boolean fireBlocked(Block block) {
        return ProtectionRules.claimedCellProtected(settings.get().protectFire, ownerOf(block));
    }

    /** Ignition with no player behind it (lightning, lava, fire spread) on a claimed cell. Always guarded. */
    boolean unattributedIgniteBlocked(Block block) {
        return ProtectionRules.claimedCellProtected(true, ownerOf(block));
    }

    /** Explosions spare blocks inside claimed cells when the {@code explosions} switch is on. */
    boolean explosionSpares(Block block) {
        return ProtectionRules.explosionSpares(settings.get().protectExplosions, ownerOf(block));
    }

    /** Dispenser output into another owner's cell, when the {@code dispensers} switch is on. */
    boolean dispenseBlocked(Block dispenser, Block target) {
        return ProtectionRules.transferBlocked(settings.get().protectDispensers, ownerOf(dispenser), ownerOf(target));
    }

    /** Dispenser-fired projectile decision. Cache only; an off switch allows every shot. */
    boolean dispenserMayFireAt(Block dispenser, Block target) {
        return ProtectionRules.dispenserProjectileMayFire(settings.get().protectDispensers, ownerOf(dispenser),
                ownerOf(target));
    }

    /** Item movement between two inventories (hoppers and the like) across owners, when the {@code hoppers} switch is on. */
    boolean hopperMoveBlocked(Block source, Block destination) {
        return ProtectionRules.transferBlocked(settings.get().protectHoppers, ownerOf(source), ownerOf(destination));
    }

    /**
     * A non-player, non-falling entity changing a block. Trampling (farmland, turtle eggs) follows the farmland switch;
     * other mob block changes follow the entity block-change switch and are always guarded inside claims.
     */
    boolean entityBlockChangeBlocked(Entity entity, Block block) {
        ProtectionSettings current = settings.get();
        UUID owner = ownerOf(block);
        boolean trample = ProtectionRules.trampleTarget(block.getType().name());
        return trample
                ? ProtectionRules.claimedCellProtected(current.protectFarmland, owner)
                : current.protectEntityBlockChange && ProtectionRules.blockChangingMob(entity.getType().name())
                        && ProtectionRules.claimedCellProtected(true, owner);
    }
}
