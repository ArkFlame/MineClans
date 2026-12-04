package com.arkflame.mineclans.listeners;

import static com.arkflame.mineclans.listeners.BukkitFakes.block;
import static com.arkflame.mineclans.listeners.BukkitFakes.directionalBlock;
import static com.arkflame.mineclans.listeners.BukkitFakes.entity;
import static com.arkflame.mineclans.listeners.BukkitFakes.holderOf;
import static com.arkflame.mineclans.listeners.BukkitFakes.location;
import static com.arkflame.mineclans.listeners.BukkitFakes.located;
import static com.arkflame.mineclans.listeners.BukkitFakes.player;
import static com.arkflame.mineclans.listeners.BukkitFakes.proxy;
import static com.arkflame.mineclans.listeners.BukkitFakes.objectMethod;
import static com.arkflame.mineclans.listeners.BukkitFakes.stateOf;
import static com.arkflame.mineclans.listeners.BukkitFakes.world;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.hanging.HangingBreakEvent.RemoveCause;
import org.bukkit.event.block.BlockIgniteEvent.IgniteCause;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.listeners.ChunkProtectionListener.Membership;

/**
 * Protection decisions of {@link ChunkProtectionListener}, driven through its package-private seams. A cell is a
 * block coordinate; each test assigns owners to cells with {@link #own(int, int, UUID)}.
 */
public class ChunkProtectionListenerTest {

    private static final UUID CLAN_A = UUID.randomUUID();
    private static final UUID CLAN_B = UUID.randomUUID();
    private static final UUID PLAYER = UUID.randomUUID();

    private final Map<String, UUID> owners = new HashMap<>();
    private final Map<UUID, Membership> memberships = new HashMap<>();
    private final Map<String, Boolean> flags = new HashMap<>();
    private final List<String> denials = new ArrayList<>();
    private final AtomicLong now = new AtomicLong(0L);
    private int loadingNotices;
    private int refreshes;
    private int inventoryRefreshes;
    private int warms;
    private int hops;
    private ProtectionRules.Grants grants = ProtectionRules.Grants.NONE;
    private boolean enderChestSwitch;

    private ChunkProtectionListener listener;

    @Before
    public void setUp() {
        listener = new ChunkProtectionListener(
                block -> owners.get(block.getX() + "," + block.getZ()),
                new ChunkProtectionListener.Members() {
                    @Override
                    public Membership cached(UUID playerId, UUID ownerId) {
                        return memberships.get(playerId);
                    }

                    @Override
                    public void warm(UUID playerId) {
                        warms++;
                    }
                },
                new ChunkProtectionListener.Notices() {
                    @Override
                    public void denied(Player player, UUID ownerId, String reasonKey) {
                        denials.add(reasonKey);
                    }

                    @Override
                    public void loading(Player player) {
                        loadingNotices++;
                    }

                    @Override
                    public void refreshBlock(Player player, Block block) {
                        refreshes++;
                    }

                    @Override
                    public void refreshInventory(Player player) {
                        inventoryRefreshes++;
                    }
                },
                (player, task) -> {
                    hops++;
                    task.run();
                },
                now::get,
                new ChunkProtectionListener.Settings() {
                    @Override
                    public boolean flag(String key) {
                        return flags.getOrDefault(key, true);
                    }

                    @Override
                    public ProtectionRules.Grants grants() {
                        return grants;
                    }

                    @Override
                    public boolean enderChestInForeignClaims() {
                        return enderChestSwitch;
                    }
                });
    }

    private void own(int x, int z, UUID clan) {
        owners.put(x + "," + z, clan);
    }

    private void member(Membership membership) {
        memberships.put(PLAYER, membership);
    }

    private static Membership enemyOfB() {
        return new Membership(CLAN_A, RelationType.ENEMY);
    }

    private Player actor() {
        return player(PLAYER, false);
    }

    // ----- break and interact cancellation -----

    @Test
    public void breakInsideEnemyClaimIsCancelledAndDenied() {
        own(5, 5, CLAN_B);
        member(enemyOfB());

        BlockBreakEvent event = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(event);

        assertTrue(event.isCancelled());
        assertEquals(Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.BREAK_BLOCKS)), denials);
    }

    @Test
    public void breakInsideOwnClaimIsAllowed() {
        own(5, 5, CLAN_B);
        member(new Membership(CLAN_B, RelationType.SAME_FACTION));

        BlockBreakEvent event = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(event);

        assertFalse(event.isCancelled());
        assertTrue(denials.isEmpty());
    }

    @Test
    public void clanlessPlayerIsDeniedInsideAnyClaim() {
        own(5, 5, CLAN_B);
        member(new Membership(null, null));

        BlockBreakEvent event = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(event);

        assertTrue(event.isCancelled());
    }

    @Test
    public void uncachedMembershipDeniesWithLoadingNoticeAndWarmsTheCache() {
        own(5, 5, CLAN_B);

        BlockBreakEvent event = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(event);

        assertTrue(event.isCancelled());
        assertEquals(1, loadingNotices);
        assertEquals(1, warms);
        assertTrue(denials.isEmpty());
    }

    @Test
    public void wildernessBreakIsNeverCancelled() {
        member(enemyOfB());

        BlockBreakEvent event = new BlockBreakEvent(block(9, 64, 9, Material.STONE), actor());
        listener.onBlockBreak(event);

        assertFalse(event.isCancelled());
    }

    @Test
    public void allyWithoutContainerGrantIsDeniedAndGrantOpensTheChest() {
        own(7, 7, CLAN_B);
        member(new Membership(CLAN_A, RelationType.ALLY));
        Block chest = block(7, 64, 7, Material.CHEST);

        PlayerInteractEvent denied = interact(chest);
        listener.onPlayerInteract(denied);
        assertTrue(denied.isCancelled());
        assertEquals(1, hops);
        assertEquals("the blocked block is re-sent to the client", 1, refreshes);

        grants = ProtectionRules.Grants.builder()
                .grant(ProtectionRules.Relation.ALLY, ProtectionRules.Capability.CONTAINER, true).build();
        listener.reloadSettings();

        PlayerInteractEvent granted = interact(chest);
        listener.onPlayerInteract(granted);
        assertFalse(granted.isCancelled());
    }

    @Test
    public void enderChestInForeignClaimOpensOnlyWhenSwitchIsOn() {
        own(3, 3, CLAN_B);
        member(enemyOfB());
        Block enderChest = block(3, 64, 3, Material.ENDER_CHEST);

        PlayerInteractEvent off = interact(enderChest);
        listener.onPlayerInteract(off);
        assertTrue("switch off keeps the claim rules", off.isCancelled());

        enderChestSwitch = true;
        listener.reloadSettings();
        PlayerInteractEvent on = interact(enderChest);
        listener.onPlayerInteract(on);
        assertFalse("switch on lets the ender chest open", on.isCancelled());
    }

    private PlayerInteractEvent interact(Block block) {
        return new PlayerInteractEvent(actor(), Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.NORTH, null);
    }

    // ----- explosions -----

    @Test
    public void explosionSparesOnlyBlocksInClaimedCells() {
        own(1, 1, CLAN_B);
        Block claimed = block(1, 64, 1, Material.STONE);
        Block wilderness = block(2, 64, 2, Material.STONE);
        EntityExplodeEvent event = new EntityExplodeEvent(entity(), location(world(), 0, 64, 0),
                new ArrayList<>(Arrays.asList(claimed, wilderness)), 1.0f);

        listener.onEntityExplode(event);

        // The event copies its block list, so the result is read from the event
        assertEquals(Arrays.asList(wilderness), event.blockList());
    }

    @Test
    public void explosionFlagOffRemovesNothingFromTheBlast() {
        own(1, 1, CLAN_B);
        flags.put("explosions", false);
        listener.reloadSettings();
        EntityExplodeEvent event = new EntityExplodeEvent(entity(), location(world(), 0, 64, 0),
                new ArrayList<>(Arrays.asList(block(1, 64, 1, Material.STONE))), 1.0f);

        listener.onEntityExplode(event);

        assertEquals(1, event.blockList().size());
    }

    // ----- pistons -----

    @Test
    public void extendingIntoAnotherClansCellIsBlocked() {
        own(0, 0, CLAN_A);
        own(1, 0, CLAN_A);
        own(3, 0, CLAN_B);
        BlockPistonExtendEvent event = new BlockPistonExtendEvent(block(0, 64, 0, Material.PISTON),
                new ArrayList<>(Arrays.asList(block(2, 64, 0, Material.STONE))), BlockFace.EAST);

        listener.onPistonExtend(event);

        assertTrue(event.isCancelled());
    }

    /**
     * Failing first: retract used to check the cell beyond the moved block (x=3) instead of the cell it is pulled
     * into (x=1, next to the piston). A wilderness block pulled into the piston's own claim was wrongly blocked.
     */
    @Test
    public void retractingWildernessBlockIntoOwnClaimIsAllowed() {
        own(0, 0, CLAN_A);
        own(1, 0, CLAN_A);
        own(3, 0, CLAN_B);
        BlockPistonRetractEvent event = new BlockPistonRetractEvent(block(0, 64, 0, Material.PISTON),
                new ArrayList<>(Arrays.asList(block(2, 64, 0, Material.STONE))), BlockFace.EAST);

        listener.onPistonRetract(event);

        assertFalse(event.isCancelled());
    }

    @Test
    public void retractingAcrossIntoAnotherClansCellIsBlocked() {
        own(0, 0, CLAN_A);
        own(1, 0, CLAN_A);
        own(2, 0, CLAN_B);
        BlockPistonRetractEvent event = new BlockPistonRetractEvent(block(0, 64, 0, Material.PISTON),
                new ArrayList<>(Arrays.asList(block(2, 64, 0, Material.STONE))), BlockFace.EAST);

        listener.onPistonRetract(event);

        assertTrue("the pulled block belongs to another clan", event.isCancelled());
    }

    // ----- denial throttle -----

    @Test
    public void denialMessagesAreThrottledToOnePerFiveSeconds() {
        own(5, 5, CLAN_B);
        member(enemyOfB());

        now.set(0L);
        cancelBreak();
        now.set(4_999L);
        cancelBreak();
        assertEquals("second denial inside the window is silent", 1, denials.size());

        now.set(5_000L);
        cancelBreak();
        assertEquals("a denial at exactly the window end is shown", 2, denials.size());
    }

    private void cancelBreak() {
        BlockBreakEvent event = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(event);
        assertTrue("the action is cancelled even when the message is silent", event.isCancelled());
    }

    // ----- placing, buckets -----

    @Test
    public void placeInsideEnemyClaimIsCancelledAndDenied() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        BlockPlaceEvent event = new BlockPlaceEvent(block(5, 64, 5, Material.STONE), null,
                block(5, 63, 5, Material.GRASS_BLOCK), null, actor(), true, null);

        listener.onBlockPlace(event);

        assertTrue(event.isCancelled());
        assertEquals(Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.PLACE_BLOCKS)), denials);
    }

    @Test
    public void allyPlaceNeedsTheBuildGrant() {
        own(5, 5, CLAN_B);
        member(new Membership(CLAN_A, RelationType.ALLY));
        BlockPlaceEvent denied = new BlockPlaceEvent(block(5, 64, 5, Material.STONE), null,
                block(5, 63, 5, Material.GRASS_BLOCK), null, actor(), true, null);
        listener.onBlockPlace(denied);
        assertTrue(denied.isCancelled());

        grants = ProtectionRules.Grants.builder()
                .grant(ProtectionRules.Relation.ALLY, ProtectionRules.Capability.BUILD, true).build();
        listener.reloadSettings();
        BlockPlaceEvent granted = new BlockPlaceEvent(block(5, 64, 5, Material.STONE), null,
                block(5, 63, 5, Material.GRASS_BLOCK), null, actor(), true, null);
        listener.onBlockPlace(granted);
        assertFalse(granted.isCancelled());
    }

    @Test
    public void bucketEmptyAndFillInsideEnemyClaimAreCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());

        PlayerBucketEmptyEvent empty = new PlayerBucketEmptyEvent(actor(), block(5, 64, 5, Material.STONE),
                BlockFace.UP, Material.WATER_BUCKET, null);
        listener.onBucketEmpty(empty);
        assertTrue(empty.isCancelled());

        PlayerBucketFillEvent fill = new PlayerBucketFillEvent(actor(), block(5, 64, 5, Material.WATER),
                BlockFace.UP, Material.BUCKET, null);
        listener.onBucketFill(fill);
        assertTrue(fill.isCancelled());
        assertEquals("the fill inside the same throttle window is silent",
                Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.USE_BUCKETS)), denials);
    }

    @Test
    public void bucketInWildernessIsAllowed() {
        member(enemyOfB());
        PlayerBucketEmptyEvent empty = new PlayerBucketEmptyEvent(actor(), block(9, 64, 9, Material.STONE),
                BlockFace.UP, Material.WATER_BUCKET, null);
        listener.onBucketEmpty(empty);
        assertFalse(empty.isCancelled());
    }

    // ----- vehicles -----

    @Test
    public void playerDamagingVehicleInEnemyClaimIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        VehicleDamageEvent event = new VehicleDamageEvent(located(Vehicle.class, 5, 64, 5), actor(), 1.0);

        listener.onVehicleDamage(event);

        assertTrue(event.isCancelled());
    }

    @Test
    public void mobDamagingVehicleIsNotCancelledByThePlayerRule() {
        own(5, 5, CLAN_B);
        VehicleDamageEvent event = new VehicleDamageEvent(located(Vehicle.class, 5, 64, 5),
                located(Entity.class, 5, 64, 5), 1.0);

        listener.onVehicleDamage(event);

        assertFalse(event.isCancelled());
    }

    @Test
    public void vehicleDestroyByPlayerInEnemyClaimIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        VehicleDestroyEvent event = new VehicleDestroyEvent(located(Vehicle.class, 5, 64, 5), actor());

        listener.onVehicleDestroy(event);

        assertTrue(event.isCancelled());
    }

    @Test
    public void vehicleRuleOffLetsPlayersDamageVehicles() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        flags.put("vehicles", false);
        listener.reloadSettings();

        VehicleDamageEvent damage = new VehicleDamageEvent(located(Vehicle.class, 5, 64, 5), actor(), 1.0);
        listener.onVehicleDamage(damage);
        VehicleDestroyEvent destroy = new VehicleDestroyEvent(located(Vehicle.class, 5, 64, 5), actor());
        listener.onVehicleDestroy(destroy);

        assertFalse(damage.isCancelled());
        assertFalse(destroy.isCancelled());
    }

    // ----- hangings (item frames, paintings) -----

    @Test
    public void playerBreakingHangingInEnemyClaimIsCancelledAndDenied() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        HangingBreakByEntityEvent event = new HangingBreakByEntityEvent(located(Hanging.class, 5, 64, 5), actor());

        listener.onHangingBreakByEntity(event);

        assertTrue(event.isCancelled());
        assertEquals(Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.BREAK_BLOCKS)), denials);
    }

    @Test
    public void mobBreakingHangingInClaimIsCancelledWithoutDenialMessage() {
        own(5, 5, CLAN_B);
        HangingBreakByEntityEvent event = new HangingBreakByEntityEvent(located(Hanging.class, 5, 64, 5),
                located(Entity.class, 5, 64, 5));

        listener.onHangingBreakByEntity(event);

        assertTrue(event.isCancelled());
        assertTrue(denials.isEmpty());
    }

    @Test
    public void physicsBreakOfHangingInClaimIsCancelledButWildernessIsNot() {
        own(5, 5, CLAN_B);
        HangingBreakEvent claimed = new HangingBreakEvent(located(Hanging.class, 5, 64, 5), RemoveCause.PHYSICS);
        listener.onHangingBreak(claimed);
        assertTrue(claimed.isCancelled());

        HangingBreakEvent wild = new HangingBreakEvent(located(Hanging.class, 9, 64, 9), RemoveCause.PHYSICS);
        listener.onHangingBreak(wild);
        assertFalse(wild.isCancelled());
    }

    @Test
    public void hangingPlaceByEnemyIsCancelledAndHangingsRuleOffAllowsIt() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        HangingPlaceEvent event = new HangingPlaceEvent(located(Hanging.class, 5, 64, 5), actor(),
                block(5, 64, 5, Material.STONE), BlockFace.NORTH, null);
        listener.onHangingPlace(event);
        assertTrue(event.isCancelled());

        flags.put("hangings", false);
        listener.reloadSettings();
        HangingPlaceEvent allowed = new HangingPlaceEvent(located(Hanging.class, 5, 64, 5), actor(),
                block(5, 64, 5, Material.STONE), BlockFace.NORTH, null);
        listener.onHangingPlace(allowed);
        assertFalse(allowed.isCancelled());
    }

    @Test
    public void hangingBreakRuleOffLetsEverythingThrough() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        flags.put("hangings", false);
        listener.reloadSettings();

        HangingBreakByEntityEvent byPlayer = new HangingBreakByEntityEvent(located(Hanging.class, 5, 64, 5), actor());
        listener.onHangingBreakByEntity(byPlayer);
        HangingBreakEvent physics = new HangingBreakEvent(located(Hanging.class, 5, 64, 5), RemoveCause.PHYSICS);
        listener.onHangingBreak(physics);

        assertFalse(byPlayer.isCancelled());
        assertFalse(physics.isCancelled());
    }

    // ----- armor stands, animals and other mobs -----

    @Test
    public void playerHittingArmorStandInEnemyClaimIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(actor(),
                located(ArmorStand.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);

        listener.onEntityDamage(hit);

        assertTrue(hit.isCancelled());
    }

    @Test
    public void playerInteractingWithArmorStandIsCancelledAndArmorStandRuleOffAllowsIt() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerInteractEntityEvent interact = new PlayerInteractEntityEvent(actor(),
                located(ArmorStand.class, 5, 64, 5));
        listener.onEntityInteract(interact);
        assertTrue(interact.isCancelled());

        flags.put("armor-stands", false);
        listener.reloadSettings();
        PlayerInteractEntityEvent allowed = new PlayerInteractEntityEvent(actor(),
                located(ArmorStand.class, 5, 64, 5));
        listener.onEntityInteract(allowed);
        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(actor(),
                located(ArmorStand.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);
        listener.onEntityDamage(hit);

        assertFalse(allowed.isCancelled());
        assertFalse(hit.isCancelled());
    }

    @Test
    public void animalsAreGuardedAndAnimalsRuleOffReleasesThem() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(actor(),
                located(Animals.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);
        listener.onEntityDamage(hit);
        assertTrue(hit.isCancelled());

        flags.put("animals", false);
        listener.reloadSettings();
        EntityDamageByEntityEvent released = new EntityDamageByEntityEvent(actor(),
                located(Animals.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);
        listener.onEntityDamage(released);
        assertFalse(released.isCancelled());
    }

    @Test
    public void hostileMobsAreNotGuardedByTheClaimRule() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(actor(),
                located(LivingEntity.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);

        listener.onEntityDamage(hit);

        assertFalse("only animals, armor stands and non-living entities are guarded", hit.isCancelled());
    }

    // ----- fluids -----

    @Test
    public void fluidFlowingFromOneClanIntoAnotherIsBlockedButOutwardFlowIsNot() {
        own(1, 1, CLAN_A);
        own(5, 5, CLAN_B);

        BlockFromToEvent intoClaim = new BlockFromToEvent(block(1, 64, 1, Material.WATER),
                block(5, 64, 5, Material.AIR));
        listener.onBlockFromTo(intoClaim);
        assertTrue(intoClaim.isCancelled());

        BlockFromToEvent outward = new BlockFromToEvent(block(5, 64, 5, Material.WATER),
                block(9, 64, 9, Material.AIR));
        listener.onBlockFromTo(outward);
        assertFalse("flow out of a claim into wilderness is allowed", outward.isCancelled());

        BlockFromToEvent fromWilderness = new BlockFromToEvent(block(9, 64, 9, Material.WATER),
                block(5, 64, 5, Material.AIR));
        listener.onBlockFromTo(fromWilderness);
        assertTrue("wilderness flow into a claim is blocked", fromWilderness.isCancelled());
    }

    @Test
    public void fluidRuleOffAllowsCrossClanFlow() {
        own(1, 1, CLAN_A);
        own(5, 5, CLAN_B);
        flags.put("fluids", false);
        listener.reloadSettings();

        BlockFromToEvent event = new BlockFromToEvent(block(1, 64, 1, Material.WATER),
                block(5, 64, 5, Material.AIR));
        listener.onBlockFromTo(event);

        assertFalse(event.isCancelled());
    }

    // ----- hopper and dispenser transfers -----

    @Test
    public void dispenserFiringAcrossClanBordersIsCancelled() {
        own(3, 3, CLAN_A);
        own(4, 3, CLAN_B);
        BlockDispenseEvent across = new BlockDispenseEvent(directionalBlock(3, 64, 3, BlockFace.EAST), null, null);
        listener.onDispense(across);
        assertTrue(across.isCancelled());

        own(4, 3, CLAN_A);
        BlockDispenseEvent within = new BlockDispenseEvent(directionalBlock(3, 64, 3, BlockFace.EAST), null, null);
        listener.onDispense(within);
        assertFalse("both cells share an owner", within.isCancelled());
    }

    @Test
    public void dispenserIntoWildernessFromClaimIsAllowedButWildernessIntoClaimIsNot() {
        own(3, 3, CLAN_A);
        BlockDispenseEvent out = new BlockDispenseEvent(directionalBlock(3, 64, 3, BlockFace.EAST), null, null);
        listener.onDispense(out);
        assertTrue("claim dispenser into wilderness is a different owner and is blocked", out.isCancelled());

        BlockDispenseEvent wild = new BlockDispenseEvent(directionalBlock(9, 64, 9, BlockFace.EAST), null, null);
        listener.onDispense(wild);
        assertFalse("two wilderness cells share no owner, so they match", wild.isCancelled());
    }

    @Test
    public void hopperMovingBetweenDifferentOwnersIsCancelled() {
        Block chest = block(3, 64, 3, Material.CHEST);
        Block hopper = block(4, 64, 3, Material.HOPPER);
        own(3, 3, CLAN_B);
        own(4, 3, CLAN_A);

        InventoryMoveItemEvent move = new InventoryMoveItemEvent(inventoryAt(chest), new ItemStack(Material.STONE),
                inventoryAt(hopper), true);
        listener.onInventoryMove(move);
        assertTrue(move.isCancelled());

        flags.put("hoppers", false);
        listener.reloadSettings();
        InventoryMoveItemEvent allowed = new InventoryMoveItemEvent(inventoryAt(chest),
                new ItemStack(Material.STONE), inventoryAt(hopper), true);
        listener.onInventoryMove(allowed);
        assertFalse(allowed.isCancelled());
    }

    private static Inventory inventoryAt(Block block) {
        return proxy(Inventory.class, (proxy, method, args) -> "getHolder".equals(method.getName())
                ? holderOf(block) : objectMethod(proxy, method, args, "inventory"));
    }

    // ----- fire -----

    @Test
    public void fireSpreadingIntoClaimIsCancelledButOtherSpreadIsNot() {
        own(5, 5, CLAN_B);
        BlockSpreadEvent fire = new BlockSpreadEvent(block(5, 64, 5, Material.AIR),
                block(4, 64, 5, Material.FIRE), stateOf(Material.FIRE));
        listener.onBlockSpread(fire);
        assertTrue(fire.isCancelled());

        BlockSpreadEvent grass = new BlockSpreadEvent(block(5, 64, 5, Material.DIRT),
                block(4, 64, 5, Material.GRASS_BLOCK), stateOf(Material.GRASS_BLOCK));
        listener.onBlockSpread(grass);
        assertFalse("only fire spread is guarded", grass.isCancelled());
    }

    @Test
    public void claimedFireBurnsOutAreCancelledAndWildernessBurnsAreNot() {
        own(5, 5, CLAN_B);
        BlockBurnEvent claimed = new BlockBurnEvent(block(5, 64, 5, Material.OAK_PLANKS));
        listener.onBlockBurn(claimed);
        assertTrue(claimed.isCancelled());

        BlockBurnEvent wild = new BlockBurnEvent(block(9, 64, 9, Material.OAK_PLANKS));
        listener.onBlockBurn(wild);
        assertFalse(wild.isCancelled());
    }

    @Test
    public void playerIgniteInEnemyClaimIsDeniedAndEnvironmentIgniteIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        BlockIgniteEvent byPlayer = new BlockIgniteEvent(block(5, 64, 5, Material.AIR), IgniteCause.FLINT_AND_STEEL,
                actor());
        listener.onBlockIgnite(byPlayer);
        assertTrue(byPlayer.isCancelled());
        assertEquals(Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.PLACE_BLOCKS)), denials);

        BlockIgniteEvent lava = new BlockIgniteEvent(block(5, 64, 5, Material.AIR), IgniteCause.LAVA, (Entity) null);
        listener.onBlockIgnite(lava);
        assertTrue(lava.isCancelled());

        BlockIgniteEvent wild = new BlockIgniteEvent(block(9, 64, 9, Material.AIR), IgniteCause.LAVA, (Entity) null);
        listener.onBlockIgnite(wild);
        assertFalse(wild.isCancelled());
    }

    @Test
    public void fireRuleOffAllowsSpreadBurnAndIgnite() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        flags.put("fire", false);
        listener.reloadSettings();

        BlockSpreadEvent spread = new BlockSpreadEvent(block(5, 64, 5, Material.AIR),
                block(4, 64, 5, Material.FIRE), stateOf(Material.FIRE));
        listener.onBlockSpread(spread);
        BlockBurnEvent burn = new BlockBurnEvent(block(5, 64, 5, Material.OAK_PLANKS));
        listener.onBlockBurn(burn);
        BlockIgniteEvent ignite = new BlockIgniteEvent(block(5, 64, 5, Material.AIR), IgniteCause.LAVA, (Entity) null);
        listener.onBlockIgnite(ignite);

        assertFalse(spread.isCancelled());
        assertFalse(burn.isCancelled());
        assertFalse(ignite.isCancelled());
    }

    // ----- trampling, ender pearls -----

    @Test
    public void mobTramplingFarmlandInClaimIsCancelledAndPlayerTrampleIsDeniedAsBreak() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        EntityChangeBlockEvent mob = new EntityChangeBlockEvent(located(LivingEntity.class, 5, 64, 5),
                block(5, 64, 5, Material.FARMLAND), (BlockData) null);
        listener.onEntityChangeBlock(mob);
        assertTrue(mob.isCancelled());

        PlayerInteractEvent jump = new PlayerInteractEvent(actor(), Action.PHYSICAL, null,
                block(5, 64, 5, Material.FARMLAND), BlockFace.UP);
        listener.onPlayerInteract(jump);
        assertTrue(jump.isCancelled());
        assertEquals(Arrays.asList(ProtectionRules.reasonKey(ProtectionRules.Action.BREAK_BLOCKS)), denials);
    }

    @Test
    public void enderPearlIntoEnemyClaimIsCancelledButCommandTeleportIsNot() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerTeleportEvent pearl = new PlayerTeleportEvent(actor(), location(world(), 5, 64, 5),
                location(world(), 5, 64, 5), PlayerTeleportEvent.TeleportCause.ENDER_PEARL);
        listener.onTeleport(pearl);
        assertTrue(pearl.isCancelled());

        PlayerTeleportEvent command = new PlayerTeleportEvent(actor(), location(world(), 5, 64, 5),
                location(world(), 5, 64, 5), PlayerTeleportEvent.TeleportCause.COMMAND);
        listener.onTeleport(command);
        assertFalse(command.isCancelled());
    }

    // ----- quit, reload -----

    @Test
    public void quitClearsTheDenialCooldownSoTheNextDenialShows() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        now.set(0L);
        cancelBreak();
        assertEquals(1, denials.size());

        listener.onQuit(new PlayerQuitEvent(actor(), "bye"));
        now.set(100L);
        cancelBreak();

        assertEquals("a quit player's cooldown is forgotten, so the next denial shows", 2, denials.size());
    }

    @Test
    public void changesToSettingsOnlyTakeEffectOnReload() {
        own(3, 3, CLAN_A);
        member(enemyOfB());
        BlockIgniteEvent before = new BlockIgniteEvent(block(3, 64, 3, Material.AIR), IgniteCause.LAVA, (Entity) null);
        flags.put("fire", false);
        listener.onBlockIgnite(before);
        assertTrue("the cached toggle is still on until reloadSettings", before.isCancelled());

        listener.reloadSettings();
        BlockIgniteEvent after = new BlockIgniteEvent(block(3, 64, 3, Material.AIR), IgniteCause.LAVA, (Entity) null);
        listener.onBlockIgnite(after);
        assertFalse(after.isCancelled());
    }

    @Test
    public void everyToggleOffAllowsEachToggledRuleAfterReload() {
        own(5, 5, CLAN_B);
        own(3, 3, CLAN_A);
        member(enemyOfB());
        for (String key : new String[] {"explosions", "pistons", "fluids", "fire", "hoppers", "dispensers",
                "hangings", "animals", "armor-stands", "vehicles", "farmland", "ender-pearls"}) {
            flags.put(key, false);
        }
        listener.reloadSettings();

        BlockFromToEvent fluid = new BlockFromToEvent(block(3, 64, 3, Material.WATER), block(5, 64, 5, Material.AIR));
        listener.onBlockFromTo(fluid);
        BlockDispenseEvent dispense = new BlockDispenseEvent(directionalBlock(3, 64, 3, BlockFace.EAST), null, null);
        listener.onDispense(dispense);
        BlockIgniteEvent ignite = new BlockIgniteEvent(block(5, 64, 5, Material.AIR), IgniteCause.LAVA, (Entity) null);
        listener.onBlockIgnite(ignite);
        EntityChangeBlockEvent trample = new EntityChangeBlockEvent(located(LivingEntity.class, 5, 64, 5),
                block(5, 64, 5, Material.FARMLAND), (BlockData) null);
        listener.onEntityChangeBlock(trample);
        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(actor(),
                located(Animals.class, 5, 64, 5), DamageCause.ENTITY_ATTACK, 1.0);
        listener.onEntityDamage(hit);
        PlayerTeleportEvent pearl = new PlayerTeleportEvent(actor(), location(world(), 5, 64, 5),
                location(world(), 5, 64, 5), PlayerTeleportEvent.TeleportCause.ENDER_PEARL);
        listener.onTeleport(pearl);
        EntityExplodeEvent blast = new EntityExplodeEvent(entity(), location(world(), 0, 64, 0),
                new ArrayList<>(Arrays.asList(block(5, 64, 5, Material.STONE))), 1.0f);
        listener.onEntityExplode(blast);

        assertFalse(fluid.isCancelled());
        assertFalse(dispense.isCancelled());
        assertFalse(ignite.isCancelled());
        assertFalse(trample.isCancelled());
        assertFalse(hit.isCancelled());
        assertFalse(pearl.isCancelled());
        assertEquals("explosions off removes nothing from the blast", 1, blast.blockList().size());
    }

    @Test
    public void reloadedGrantsApplyToTruceAndAllyFromConfigValues() {
        own(5, 5, CLAN_B);
        member(new Membership(CLAN_A, RelationType.TRUCE));
        grants = ProtectionRules.Grants.builder()
                .grant(ProtectionRules.Relation.TRUCE, ProtectionRules.Capability.BREAK, true)
                .grant(ProtectionRules.Relation.ALLY, ProtectionRules.Capability.BREAK, true).build();
        listener.reloadSettings();

        BlockBreakEvent truceBreak = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(truceBreak);
        assertFalse("truce break is granted", truceBreak.isCancelled());

        BlockPlaceEvent truceBuild = new BlockPlaceEvent(block(5, 64, 5, Material.STONE), null,
                block(5, 63, 5, Material.GRASS_BLOCK), null, actor(), true, null);
        listener.onBlockPlace(truceBuild);
        assertTrue("build was not granted to truce", truceBuild.isCancelled());

        member(new Membership(CLAN_A, RelationType.ALLY));
        BlockBreakEvent allyBreak = new BlockBreakEvent(block(5, 64, 5, Material.STONE), actor());
        listener.onBlockBreak(allyBreak);
        assertFalse("ally break is granted too", allyBreak.isCancelled());
    }

    // ----- gap closures: boarding, placing entities, fishing, mob block changes, turtle eggs -----

    /** A non-living entity of the given type at a block position, for entity-type checks. */
    private static Entity typedEntity(EntityType type, int x, int y, int z) {
        return proxy(Entity.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getType":
                    return type;
                case "getLocation":
                    return location(world(), x, y, z);
                default:
                    return objectMethod(proxy, method, args, type + "@" + x + "," + z);
            }
        });
    }

    @Test
    public void enemyBoardingAVehicleInAClaimIsCancelledAndDenied() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        VehicleEnterEvent event = new VehicleEnterEvent(located(Vehicle.class, 5, 64, 5), actor());

        listener.onVehicleEnter(event);

        assertTrue(event.isCancelled());
        assertTrue(denials.contains("factions.action.use_vehicles"));
    }

    @Test
    public void allyBoardingNeedsTheInteractGrantAndMobsAreNotChecked() {
        own(5, 5, CLAN_B);
        member(new Membership(CLAN_A, RelationType.ALLY));
        VehicleEnterEvent denied = new VehicleEnterEvent(located(Vehicle.class, 5, 64, 5), actor());
        listener.onVehicleEnter(denied);
        assertTrue("ally without interact grant is denied", denied.isCancelled());

        grants = ProtectionRules.Grants.builder().grant(ProtectionRules.Relation.ALLY,
                ProtectionRules.Capability.INTERACT, true).build();
        listener.reloadSettings();
        VehicleEnterEvent granted = new VehicleEnterEvent(located(Vehicle.class, 5, 64, 5), actor());
        listener.onVehicleEnter(granted);
        assertFalse("interact grant lets the ally board", granted.isCancelled());

        VehicleEnterEvent mob = new VehicleEnterEvent(located(Vehicle.class, 5, 64, 5),
                located(Entity.class, 5, 64, 5));
        listener.onVehicleEnter(mob);
        assertFalse("a mob boarding is not a player action", mob.isCancelled());
    }

    @Test
    public void vehicleRuleOffLetsPlayersBoardVehicles() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        flags.put("vehicles", false);
        listener.reloadSettings();

        VehicleEnterEvent event = new VehicleEnterEvent(located(Vehicle.class, 5, 64, 5), actor());
        listener.onVehicleEnter(event);

        assertFalse(event.isCancelled());
    }

    @Test
    public void enemyPlacingAnArmorStandIntoAClaimIsCancelledAndSwitchOffAllowsIt() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        // The armor stand lands on the face above the clicked block, which is inside the claim column (5, 5)
        PlayerInteractEvent place = new PlayerInteractEvent(actor(), Action.RIGHT_CLICK_BLOCK,
                new ItemStack(Material.ARMOR_STAND), block(5, 64, 5, Material.STONE), BlockFace.UP, null);
        listener.onPlayerInteract(place);
        assertTrue("armor stand placement is cancelled", place.isCancelled());
        // Denied placement must not leave a ghost item: the block and the inventory are resent to the client
        assertEquals("denied placement resends the placed-at block", 1, refreshes);
        assertEquals("denied placement resends the inventory", 1, inventoryRefreshes);

        flags.put("entity-placement", false);
        listener.reloadSettings();
        PlayerInteractEvent allowed = new PlayerInteractEvent(actor(), Action.RIGHT_CLICK_BLOCK,
                new ItemStack(Material.ARMOR_STAND), block(5, 64, 5, Material.STONE), BlockFace.UP, null);
        listener.onPlayerInteract(allowed);
        assertFalse("switch off allows placement", allowed.isCancelled());
    }

    @Test
    public void placingAnItemThatIsNotAnEntityIsNotChangedByTheEntityRule() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerInteractEvent stone = new PlayerInteractEvent(actor(), Action.RIGHT_CLICK_BLOCK,
                new ItemStack(Material.STONE), block(5, 64, 5, Material.GRASS_BLOCK), BlockFace.UP, null);

        listener.onPlayerInteract(stone);

        // Block placement is judged by BlockPlaceEvent, not here
        assertFalse(stone.isCancelled());
    }

    @Test
    public void enemyFishingUpAnArmorStandInAClaimIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerFishEvent caught = new PlayerFishEvent(actor(), typedEntity(EntityType.ARMOR_STAND, 5, 64, 5), null,
                PlayerFishEvent.State.CAUGHT_ENTITY);

        listener.onPlayerFish(caught);

        assertTrue(caught.isCancelled());
    }

    @Test
    public void fishingAPlayerOrCatchingAFishIsNotHandledHere() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerFishEvent fish = new PlayerFishEvent(actor(), typedEntity(EntityType.ARMOR_STAND, 5, 64, 5), null,
                PlayerFishEvent.State.CAUGHT_FISH);
        listener.onPlayerFish(fish);
        assertFalse(fish.isCancelled());
    }

    @Test
    public void endermanTakingABlockInAClaimIsCancelledOnlyWhenTheSwitchIsOn() {
        own(5, 5, CLAN_B);
        EntityChangeBlockEvent take = new EntityChangeBlockEvent(typedEntity(EntityType.ENDERMAN, 5, 64, 5),
                block(5, 64, 5, Material.STONE), (BlockData) null);
        listener.onEntityChangeBlock(take);
        assertTrue("enderman in a claim is cancelled", take.isCancelled());

        EntityChangeBlockEvent wilderness = new EntityChangeBlockEvent(typedEntity(EntityType.ENDERMAN, 9, 64, 9),
                block(9, 64, 9, Material.STONE), (BlockData) null);
        listener.onEntityChangeBlock(wilderness);
        assertFalse("wilderness is never protected", wilderness.isCancelled());

        EntityChangeBlockEvent sheep = new EntityChangeBlockEvent(typedEntity(EntityType.SHEEP, 5, 64, 5),
                block(5, 64, 5, Material.GRASS_BLOCK), (BlockData) null);
        listener.onEntityChangeBlock(sheep);
        assertFalse("sheep eating grass is not guarded", sheep.isCancelled());

        flags.put("entity-block-change", false);
        listener.reloadSettings();
        EntityChangeBlockEvent off = new EntityChangeBlockEvent(typedEntity(EntityType.ENDERMAN, 5, 64, 5),
                block(5, 64, 5, Material.STONE), (BlockData) null);
        listener.onEntityChangeBlock(off);
        assertFalse("switch off lets endermen work", off.isCancelled());
    }

    @Test
    public void fallingBlocksSettlingInAClaimAreLeftToPhysics() {
        own(5, 5, CLAN_B);
        EntityChangeBlockEvent sand = new EntityChangeBlockEvent(typedEntity(EntityType.FALLING_BLOCK, 5, 64, 5),
                block(5, 64, 5, Material.AIR), (BlockData) null);
        listener.onEntityChangeBlock(sand);
        assertFalse(sand.isCancelled());
    }

    @Test
    public void playerTramplingTurtleEggInAClaimIsCancelled() {
        own(5, 5, CLAN_B);
        member(enemyOfB());
        PlayerInteractEvent trample = new PlayerInteractEvent(actor(), Action.PHYSICAL, null,
                block(5, 64, 5, Material.TURTLE_EGG), null, null);

        listener.onPlayerInteract(trample);

        assertTrue(trample.isCancelled());
    }

    @Test
    public void mobTramplingTurtleEggUsesTheFarmlandSwitch() {
        own(5, 5, CLAN_B);
        EntityChangeBlockEvent mob = new EntityChangeBlockEvent(located(LivingEntity.class, 5, 64, 5),
                block(5, 64, 5, Material.TURTLE_EGG), (BlockData) null);
        listener.onEntityChangeBlock(mob);
        assertTrue("a mob breaking a claimed turtle egg is trampling", mob.isCancelled());

        flags.put("farmland", false);
        listener.reloadSettings();
        EntityChangeBlockEvent off = new EntityChangeBlockEvent(located(LivingEntity.class, 5, 64, 5),
                block(5, 64, 5, Material.TURTLE_EGG), (BlockData) null);
        listener.onEntityChangeBlock(off);
        assertFalse("farmland switch off also frees turtle eggs", off.isCancelled());
    }
}
