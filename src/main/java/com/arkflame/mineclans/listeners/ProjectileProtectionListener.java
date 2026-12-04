package com.arkflame.mineclans.listeners;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;

/**
 * A projectile from a player may not switch a button, pressure plate, target or bell inside a claim that player may not
 * interact with. Arrows and other projectiles are otherwise free to hit these blocks, so a bow could open a foreign
 * base's door-linked redstone from outside. The decision reuses the interact grant of protection.yml (ally and truce
 * switches) and the per-player trust list, through {@link ChunkProtectionListener#mayInteractWithBlock}.
 *
 * <p>Registered only after {@code ProjectileHitEvent#getHitBlock} is probed, which is 1.11+. Non-player shooters, such
 * as dispensers, are not covered. Cancelling the event is best effort: the projectile is removed as well, but the
 * server may still apply the switch on versions that ignore the cancel. Unverified on a live server.
 */
public final class ProjectileProtectionListener implements Listener {

    private final BooleanSupplier enabled;
    private final BiPredicate<Player, Block> mayInteract;

    public ProjectileProtectionListener(BooleanSupplier enabled, BiPredicate<Player, Block> mayInteract) {
        this.enabled = enabled;
        this.mayInteract = mayInteract;
    }

    /** Blocks a projectile can switch on hit. Names are matched so the check holds on every supported version. */
    static boolean switchable(Material material) {
        String name = material.name();
        return name.endsWith("_BUTTON") || name.endsWith("_PLATE") || name.equals("TARGET") || name.equals("BELL");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        Block block = event.getHitBlock();
        if (block == null || !switchable(block.getType())) {
            return;
        }
        if (!(event.getEntity().getShooter() instanceof Player)) {
            return;
        }
        Player shooter = (Player) event.getEntity().getShooter();
        if (mayInteract.test(shooter, block)) {
            return;
        }
        event.setCancelled(true);
        event.getEntity().remove();
    }
}
