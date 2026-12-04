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
import org.bukkit.projectiles.BlockProjectileSource;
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
        return new ProjectileProtectionListener(() -> switchOn, decision, (source, target) -> {
            shot.asked.set(true);
            shot.askedBlock.set(target);
            return false;
        });
    }

    /** A dispenser shooter whose {@link BlockProjectileSource#getBlock} is the given block. */
    private static BlockProjectileSource dispenser(Block block) {
        return (BlockProjectileSource) Proxy.newProxyInstance(BlockProjectileSource.class.getClassLoader(),
                new Class<?>[] {BlockProjectileSource.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getBlock":
                            return block;
                        case "toString":
                            return "fake-dispenser";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    /** Dispenser predicate that records its two arguments and returns the given answer. */
    private static final class DispenserDecision implements BiPredicate<Block, Block> {
        final boolean answer;
        final AtomicReference<Block> source = new AtomicReference<>();
        final AtomicReference<Block> target = new AtomicReference<>();
        final AtomicBoolean asked = new AtomicBoolean();

        DispenserDecision(boolean answer) {
            this.answer = answer;
        }

        @Override
        public boolean test(Block dispenser, Block hit) {
            asked.set(true);
            source.set(dispenser);
            target.set(hit);
            return answer;
        }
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
    public void dispenserInsideTheSameClaimIsAllowedAndGetsBothBlocks() {
        Block dispenserBlock = BukkitFakes.block(10, 64, 10, Material.DISPENSER);
        Block button = BukkitFakes.block(11, 64, 10, Material.STONE_BUTTON);
        Shot shot = new Shot(dispenser(dispenserBlock));
        DispenserDecision decision = new DispenserDecision(true);
        ProjectileHitEvent event = hit(shot, button);
        new ProjectileProtectionListener(() -> true, (player, block) -> false, decision).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(shot.removed.get());
        assertTrue(decision.asked.get());
        assertTrue(decision.source.get() == dispenserBlock);
        assertTrue(decision.target.get() == button);
    }

    @Test
    public void dispenserOutsideTheClaimIsCancelledAndRemoved() {
        Block dispenserBlock = BukkitFakes.block(20, 64, 20, Material.DISPENSER);
        Block plate = BukkitFakes.block(21, 64, 20, Material.STONE_PRESSURE_PLATE);
        Shot shot = new Shot(dispenser(dispenserBlock));
        DispenserDecision decision = new DispenserDecision(false);
        ProjectileHitEvent event = hit(shot, plate);
        new ProjectileProtectionListener(() -> true, (player, block) -> true, decision).onProjectileHit(event);
        assertTrue(event.isCancelled());
        assertTrue(shot.removed.get());
        assertTrue(decision.asked.get());
    }

    @Test
    public void dispenserShotAtAnUnswitchableBlockIsNeverAskedAbout() {
        Block dispenserBlock = BukkitFakes.block(30, 64, 30, Material.DISPENSER);
        Shot shot = new Shot(dispenser(dispenserBlock));
        DispenserDecision decision = new DispenserDecision(false);
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(31, 64, 30, Material.STONE));
        new ProjectileProtectionListener(() -> true, (player, block) -> false, decision).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(decision.asked.get());
    }

    @Test
    public void dispenserIsIgnoredWhenTheSwitchIsOff() {
        Block dispenserBlock = BukkitFakes.block(40, 64, 40, Material.DISPENSER);
        Shot shot = new Shot(dispenser(dispenserBlock));
        DispenserDecision decision = new DispenserDecision(false);
        ProjectileHitEvent event = hit(shot, BukkitFakes.block(41, 64, 40, Material.OAK_BUTTON));
        new ProjectileProtectionListener(() -> false, (player, block) -> false, decision).onProjectileHit(event);
        assertFalse(event.isCancelled());
        assertFalse(decision.asked.get());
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

    /** A block in another region: its material must not be read on this thread. Reading it fails the test. */
    private static Block foreignBlock(AtomicBoolean materialRead) {
        return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getType":
                            materialRead.set(true);
                            return Material.OAK_BUTTON;
                        case "toString":
                            return "foreign-block";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    @Test
    public void deniedShotAtAForeignRegionBlockIsCancelledWithoutReadingItsMaterial() {
        Shot shot = new Shot(shooter());
        AtomicBoolean materialRead = new AtomicBoolean();
        ProjectileHitEvent event = hit(shot, foreignBlock(materialRead));
        new ProjectileProtectionListener(() -> true, (player, block) -> false, (source, target) -> false,
                block -> false).onProjectileHit(event);
        assertFalse(materialRead.get());
        assertTrue(event.isCancelled());
        assertTrue(shot.removed.get());
    }

    @Test
    public void allowedShotAtAForeignRegionBlockIsLeftAloneWithoutReadingItsMaterial() {
        Shot shot = new Shot(shooter());
        AtomicBoolean materialRead = new AtomicBoolean();
        ProjectileHitEvent event = hit(shot, foreignBlock(materialRead));
        new ProjectileProtectionListener(() -> true, (player, block) -> true, (source, target) -> true,
                block -> false).onProjectileHit(event);
        assertFalse(materialRead.get());
        assertFalse(event.isCancelled());
        assertFalse(shot.removed.get());
    }

    @Test
    public void ownedBlockStillReadsItsMaterialAndUnswitchableBlocksAreNotAsked() {
        Shot shot = new Shot(shooter());
        AtomicBoolean materialRead = new AtomicBoolean();
        Block owned = foreignBlock(materialRead);
        ProjectileHitEvent event = hit(shot, owned);
        new ProjectileProtectionListener(() -> true, (player, block) -> false, (source, target) -> false,
                block -> true).onProjectileHit(event);
        assertTrue(materialRead.get());
        assertTrue(event.isCancelled()); // the fake reports OAK_BUTTON, a switchable block
    }

    /** A block that records any read of its material, state or chunk. Coordinates and world are not tracked. */
    private static Block touchTracked(AtomicBoolean touched) {
        return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getType":
                        case "getState":
                        case "getChunk":
                            touched.set(true);
                            return null;
                        case "toString":
                            return "tracked-block";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    /**
     * A foreign dispenser shot is decided from the dispenser's block handle alone. The dispenser's material, state and
     * chunk are never read (the claim owner needs only its coordinates and world), and neither is the hit block's.
     */
    @Test
    public void dispenserShooterIsDecidedFromItsBlockHandleWithoutReadingMaterialOrState() {
        AtomicBoolean dispenserTouched = new AtomicBoolean();
        AtomicBoolean hitTouched = new AtomicBoolean();
        Block dispenserBlock = touchTracked(dispenserTouched);
        Shot shot = new Shot(dispenser(dispenserBlock));
        DispenserDecision decision = new DispenserDecision(false);
        ProjectileHitEvent event = hit(shot, touchTracked(hitTouched));
        new ProjectileProtectionListener(() -> true, (player, block) -> true, decision, block -> false)
                .onProjectileHit(event);
        assertTrue(decision.asked.get());
        assertTrue("the decision receives the dispenser's own handle", decision.source.get() == dispenserBlock);
        assertFalse(dispenserTouched.get());
        assertFalse(hitTouched.get());
        assertTrue(event.isCancelled());
        assertTrue(shot.removed.get());
    }
}
