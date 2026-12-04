package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.junit.Test;

/**
 * Projectile switch protection, run with the shared Proxy fakes. The decision is a stub, so these tests cover the
 * listener's own rules: which blocks count, who fired, the switch, and what cancel and removal do.
 */
public class ProjectileProtectionListenerTest {

    private static final UUID SHOOTER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    /** Records whether the projectile was removed, and which block the decision was asked about. */
    private static final class Shot {
        final AtomicBoolean removed = new AtomicBoolean();
        final AtomicBoolean asked = new AtomicBoolean();
        final AtomicReference<Block> askedBlock = new AtomicReference<>();
        final Projectile projectile;

        Shot(ProjectileSource shooter) {
            this.projectile = (Projectile) Proxy.newProxyInstance(Projectile.class.getClassLoader(),
                    new Class<?>[] {Projectile.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getShooter":
                                return shooter;
                            case "remove":
                                removed.set(true);
                                return null;
                            case "toString":
                                return "fake-projectile";
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            default:
                                return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                        }
                    });
        }
    }

    private static Player shooter() {
        return BukkitFakes.player(SHOOTER_ID, false);
    }

    private static ProjectileProtectionListener listener(boolean switchOn, boolean allowed, Shot shot) {
        BiPredicate<Player, Block> decision = (player, block) -> {
            shot.asked.set(true);
            shot.askedBlock.set(block);
            return allowed;
        };
        return new ProjectileProtectionListener(() -> switchOn, decision);
    }

    private static ProjectileHitEvent hit(Shot shot, Block block) {
        return new ProjectileHitEvent(shot.projectile, block);
    }

    @Test
    public void deniedPlayerHittingAButtonIsCancelledAndTheProjectileRemoved() {
        Shot shot = new Shot(shooter());
        Block button = BukkitFakes.block(1, 64, 1, Material.STONE_BUTTON);
        ProjectileHitEvent event = hit(shot, button);
        listener(true, false, shot).onProjectileHit(event);
        assertTrue(event.isCancelled());
        assertTrue(shot.removed.get());
        assertTrue(shot.askedBlock.get() == button);
    }

    @Test
    public void allowedPlayerHittingAButtonPassesThrough() {
        Shot shot = new Shot(shooter());
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(1, 64, 1, Material.OAK_BUTTON));
        listener(true, true, shot).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(shot.removed.get());
        assertTrue(shot.asked.get());
    }

    @Test
    public void pressurePlatesTargetsAndBellsAreGuarded() {
        Material[] guarded = {Material.STONE_PRESSURE_PLATE, Material.TARGET, Material.BELL};
        for (Material material : guarded) {
            Shot shot = new Shot(shooter());
            ProjectileHitEvent event = hit(shot, BukkitFakes.block(2, 64, 2, material));
            listener(true, false, shot).onProjectileHit(event);
            assertTrue(material + " should be guarded", event.isCancelled());
        }
    }

    @Test
    public void otherBlocksAreNeverAskedAbout() {
        Shot shot = new Shot(shooter());
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(3, 64, 3, Material.STONE));
        listener(true, false, shot).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(shot.asked.get());
    }

    @Test
    public void projectileWithoutAPlayerShooterIsIgnored() {
        Shot shot = new Shot(null);
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(4, 64, 4, Material.LEVER));
        listener(true, false, shot).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(shot.removed.get());
    }

    @Test
    public void switchOffLeavesEveryHitAlone() {
        Shot shot = new Shot(shooter());
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(5, 64, 5, Material.STONE_BUTTON));
        listener(false, false, shot).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(shot.asked.get());
    }

    @Test
    public void switchableMaterialsMatchButtonsPlatesTargetsAndBellsOnly() {
        assertTrue(ProjectileProtectionListener.switchable(Material.STONE_BUTTON));
        assertTrue(ProjectileProtectionListener.switchable(Material.OAK_BUTTON));
        assertTrue(ProjectileProtectionListener.switchable(Material.HEAVY_WEIGHTED_PRESSURE_PLATE));
        assertTrue(ProjectileProtectionListener.switchable(Material.TARGET));
        assertTrue(ProjectileProtectionListener.switchable(Material.BELL));
        assertFalse(ProjectileProtectionListener.switchable(Material.LEVER));
        assertFalse(ProjectileProtectionListener.switchable(Material.STONE));
        assertEquals(false, ProjectileProtectionListener.switchable(Material.CHEST));
    }
}
