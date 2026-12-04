package com.arkflame.mineclans.listeners;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.projectiles.BlockProjectileSource;

/**
 * A projectile may not switch a button, pressure plate, target or bell inside a claim that its shooter may not
 * interact with. Arrows and other projectiles are otherwise free to hit these blocks, so a bow or a dispenser could
 * open a foreign base's door-linked redstone from outside.
 *
 * <p>A player shooter is decided by {@link ChunkProtectionListener#mayInteractWithBlock}, which reuses the interact grant
 * of protection.yml (ally and truce switches) and the per-player trust list. A dispenser shooter
 * ({@link BlockProjectileSource}, present since 1.8) is decided by the dispenser predicate: with the {@code dispensers}
 * switch off every shot is allowed; with it on, a shot is allowed when the hit block is unclaimed or the dispenser sits
 * in the same owner's claim, and denied otherwise (see {@link ProtectionRules#dispenserProjectileMayFire}). Any other
 * shooter, or none, is left alone.
 *
 * <p>Registered only after {@code ProjectileHitEvent#getHitBlock} is probed, which is 1.11+. Cancelling the event is best
 * effort: the projectile is removed as well, but the server may still apply the switch on versions that ignore the
 * cancel. Unverified on a live server.
 */
public final class ProjectileProtectionListener implements Listener {

    private final BooleanSupplier enabled;
    private final BiPredicate<Player, Block> mayInteract;
    private final BiPredicate<Block, Block> dispenserMayFire;
    private final Predicate<Block> ownsBlock;

    /** Region-owned for every block: the test and single-thread server behaviour. */
    public ProjectileProtectionListener(BooleanSupplier enabled, BiPredicate<Player, Block> mayInteract,
            BiPredicate<Block, Block> dispenserMayFire) {
        this(enabled, mayInteract, dispenserMayFire, block -> true);
    }

    /**
     * @param mayInteract decision for a player shooter: may this player interact with the block
     * @param dispenserMayFire decision for a dispenser shooter: first argument is the dispenser block, second the hit
     *        block
     * @param ownsBlock true when the current thread owns the block's region, so the block's material may be read. On
     *        Folia a hit block can lie in another region; see the class note.
     */
    public ProjectileProtectionListener(BooleanSupplier enabled, BiPredicate<Player, Block> mayInteract,
            BiPredicate<Block, Block> dispenserMayFire, Predicate<Block> ownsBlock) {
        this.enabled = enabled;
        this.mayInteract = mayInteract;
        this.dispenserMayFire = dispenserMayFire;
        this.ownsBlock = ownsBlock;
    }

    /** Blocks a projectile can switch on hit. Names are matched so the check holds on every supported version. */
    static boolean switchable(Material material) {
        String name = material.name();
        return name.endsWith("_BUTTON") || name.endsWith("_PLATE") || name.equals("TARGET") || name.equals("BELL");
    }

    /**
     * The material is read only where this thread owns the hit block. A hit in another region (Folia) is not
     * readable here, so it is decided from the claim data alone: the claim lookups are in memory and need no block
     * state. The decision for an unclaimed chunk is always "allowed", so such a hit is left alone. For a claimed chunk
     * the answer is "deny" for a shooter who may not interact there, and the projectile is removed whatever block it
     * hit. That is a deliberate over-approximation, limited to hits across a region border.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        Block block = event.getHitBlock();
        if (block == null) {
            return;
        }
        if (ownsBlock.test(block) && !switchable(block.getType())) {
            return;
        }
        if (!isAllowed(event.getEntity().getShooter(), block)) {
            event.setCancelled(true);
            event.getEntity().remove();
        }
    }

    /** True when the projectile may switch the block, or when its shooter is not one this guard decides about. */
    private boolean isAllowed(Object shooter, Block block) {
        if (shooter instanceof Player) {
            return mayInteract.test((Player) shooter, block);
        }
        if (shooter instanceof BlockProjectileSource) {
            // The dispenser handle is used only for its coordinates and world (the claim owner lookup). It is not a read
            // of the dispenser's region state, so it is safe on a foreign Folia region. See PERFORMANCE.md section 14.
            return dispenserMayFire.test(((BlockProjectileSource) shooter).getBlock(), block);
        }
        return true;
    }
}
