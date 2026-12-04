package com.arkflame.mineclans.listeners;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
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
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimTrustRules;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.utils.Materials;

/**
 * Handles protection of claimed chunks for Factions.
 *
 * Player actions are checked against the actor's clan (enemies and clanless
 * players are blocked; allies and truce partners pass only where protection.yml
 * grants the capability). A player whose clan is not cached yet is denied with a
 * "still loading" notice. Non-player actions such as pistons, fluids, fire,
 * dispensers and hoppers are checked by ownership: they may not move or change
 * a block between two different owners. Each server-wide rule has a toggle under
 * {@code protections} in claim-flags.yml. Lookups use the cached claim map only.
 */
public class ChunkProtectionListener implements Listener {

    private final Claims claims;
    private final Members members;
    private final Notices notices;
    private final Hop hop;
    private final LongSupplier clock;
    private final Settings settings;

    private final Map<UUID, Long> protectionMessageCooldowns = new ConcurrentHashMap<>();
    private static final long PROTECTION_MESSAGE_COOLDOWN_MS = 5000; // 5 seconds

    private volatile boolean protectExplosions;
    private volatile boolean protectPistons;
    private volatile boolean protectFluids;
    private volatile boolean protectFire;
    private volatile boolean protectHoppers;
    private volatile boolean protectDispensers;
    private volatile boolean protectHangings;
    private volatile boolean protectAnimals;
    private volatile boolean protectArmorStands;
    private volatile boolean protectVehicles;
    private volatile boolean protectFarmland;
    private volatile boolean protectEnderPearls;
    /** protections.entity-block-change: endermen, withers, ender dragons and ravagers cannot change claimed blocks. */
    private volatile boolean protectEntityBlockChange;
    /** protections.entity-placement: armor stands, end crystals and vehicles cannot be placed by outsiders. */
    private volatile boolean protectEntityPlacement;
    /** Allies' and truce partners' grants from protection.yml; NONE when the feature is off. */
    private volatile ProtectionRules.Grants grants = ProtectionRules.Grants.NONE;
    /** trust.yml actions a per-player trust grant covers; empty when trust is off. */
    private volatile EnumSet<ProtectionRules.Capability> trustActions = EnumSet.noneOf(ProtectionRules.Capability.class);
    /** The three precomputed trust states for {@link #trustActions}, so the event path allocates nothing for trust. */
    private volatile ProtectionRules.Trust[] trustStates = ProtectionRules.Trust.states(trustActions);
    /** protection.yml {@code ender-chest-in-foreign-claims}: opening an ender chest in a foreign claim is allowed. */
    private volatile boolean enderChestInForeignClaims;

    public ChunkProtectionListener(MineClans plugin) {
        this(new PluginClaims(plugin), new PluginMembers(plugin), new PluginNotices(plugin),
                MineClans::runForEntity, System::currentTimeMillis, new ConfigSettings(plugin));
    }

    /** Test seam: every collaborator is injected, so the listener runs without a MineClans instance. */
    ChunkProtectionListener(Claims claims, Members members, Notices notices, Hop hop, LongSupplier clock,
            Settings settings) {
        this.claims = claims;
        this.members = members;
        this.notices = notices;
        this.hop = hop;
        this.clock = clock;
        this.settings = settings;
        reloadSettings();
    }

    /** Re-reads the {@code protections} toggles from claim-flags.yml. Safe to call from any thread. */
    public void reloadSettings() {
        this.protectExplosions = settings.flag("explosions");
        this.protectPistons = settings.flag("pistons");
        this.protectFluids = settings.flag("fluids");
        this.protectFire = settings.flag("fire");
        this.protectHoppers = settings.flag("hoppers");
        this.protectDispensers = settings.flag("dispensers");
        this.protectHangings = settings.flag("hangings");
        this.protectAnimals = settings.flag("animals");
        this.protectArmorStands = settings.flag("armor-stands");
        this.protectVehicles = settings.flag("vehicles");
        this.protectFarmland = settings.flag("farmland");
        this.protectEnderPearls = settings.flag("ender-pearls");
        this.protectEntityBlockChange = settings.flag("entity-block-change");
        this.protectEntityPlacement = settings.flag("entity-placement");
        this.grants = settings.grants();
        this.trustActions = settings.trustActions();
        this.trustStates = ProtectionRules.Trust.states(trustActions);
        this.enderChestInForeignClaims = settings.enderChestInForeignClaims();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        protectionMessageCooldowns.remove(event.getPlayer().getUniqueId());
    }

    /**
     * Core protection logic - determines if a player can perform an action in a
     * chunk
     *
     * @param player     The player attempting the action
     * @param block      The block being affected
     * @param event      The event that can be cancelled
     * @param action     The player action, which also selects the denial message
     * @return true if the action should be allowed, false if it should be blocked
     */
    private boolean canPlayerModifyInChunk(Player player, Block block, Cancellable event,
            ProtectionRules.Action action) {
        if (player == null || block == null) {
            return true;
        }

        UUID claimingFactionId = ownerOf(block);
        // Wilderness and operators need no faction lookup
        if (claimingFactionId == null || player.isOp()) {
            return true;
        }

        // Only the owning clan's members stand as OWN. Allies and truce partners pass only where the owner granted
        // this capability in protection.yml. Clanless players and enemies are always denied.
        ProtectionRules.Capability capability = ProtectionRules.capabilityOf(action,
                action == ProtectionRules.Action.INTERACT_BLOCKS && isContainer(block));
        Membership member = members.cached(player.getUniqueId(), claimingFactionId);
        if (member == null) {
            // Membership is not in memory yet: deny, and warm the cache for the player's next action
            members.warm(player.getUniqueId());
        }
        UUID actorClanId = member == null ? null : member.clanId;
        RelationType toOwner = member == null ? null : member.toOwner;
        // Per-player trust is checked after the relation and never for enemies. While the owner's trust list is
        // loading, a covered action denies with the loading message instead of guessing.
        ProtectionRules.Trust trust = ProtectionRules.Trust.state(trustStates,
                members.trusted(player.getUniqueId(), claimingFactionId));
        ProtectionRules.Verdict verdict = ProtectionRules.playerVerdict(claimingFactionId,
                actorClanId, ProtectionRules.standingOf(toOwner), member != null, false, capability, grants, trust);
        if (verdict == ProtectionRules.Verdict.ALLOW) {
            return true;
        }

        // Otherwise, cancel the event and notify the player, at most once per cooldown window
        if (event != null) {
            event.setCancelled(true);
            if (verdict == ProtectionRules.Verdict.DENY) {
                notices.raided(player, claimingFactionId, block);
            }
            if (takeMessageSlot(player.getUniqueId())) {
                if (verdict == ProtectionRules.Verdict.DENY_LOADING) {
                    notices.loading(player);
                } else {
                    notices.denied(player, claimingFactionId, ProtectionRules.reasonKey(action));
                }
            }
        }
        return false;
    }

    /**
     * Interact decision for a non-event actor, such as a projectile's shooter or a lectern book taken by a player. Uses
     * the same owner, relation, grant and trust rules as a right-click on the block, and never cancels anything.
     */
    public boolean mayInteractWithBlock(Player player, Block block) {
        return canPlayerModifyInChunk(player, block, null, ProtectionRules.Action.INTERACT_BLOCKS);
    }

    /**
     * Dispenser-fired projectile decision: when the {@code dispensers} switch is on, the dispenser's chunk owner must
     * match the hit block's owner, or the hit block must be unclaimed. When the switch is off, every shot is allowed.
     * Cache only, never cancels anything, and never blocks the main thread.
     */
    public boolean dispenserMayFireAt(Block dispenser, Block target) {
        return ProtectionRules.dispenserProjectileMayFire(protectDispensers, ownerOf(dispenser), ownerOf(target));
    }

    /** True when the block is a container (chest, barrel, hopper, furnace, shulker box and similar). */
    private static boolean isContainer(Block block) {
        return block.getState() instanceof InventoryHolder;
    }

    /** Owning faction of the chunk holding the block, or null when unclaimed. Cache only. */
    private UUID ownerOf(Block block) {
        return block == null ? null : claims.ownerOf(block);
    }

    private boolean isClaimed(Block block) {
        return ownerOf(block) != null;
    }

    /** The player behind a damage source: the player itself or a projectile's player shooter. */
    private static Player playerSource(Entity entity) {
        if (entity instanceof Player) {
            return (Player) entity;
        }
        if (entity instanceof Projectile && ((Projectile) entity).getShooter() instanceof Player) {
            return (Player) ((Projectile) entity).getShooter();
        }
        return null;
    }

    /** Block behind an inventory, used for hopper and dispenser transfers. Null when unknown. */
    private static Block blockOf(Inventory inventory) {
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

    private boolean protectsMob(Entity entity) {
        return ProtectionRules.entityGuarded(mobKind(entity), protectAnimals, protectArmorStands);
    }

    private static ProtectionRules.MobKind mobKind(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            return ProtectionRules.MobKind.NON_LIVING;
        }
        if (entity instanceof ArmorStand) {
            return ProtectionRules.MobKind.ARMOR_STAND;
        }
        return entity instanceof Animals ? ProtectionRules.MobKind.ANIMAL : ProtectionRules.MobKind.OTHER_LIVING;
    }

    /** Claims the player's message cooldown slot; false while the previous message is still in its window. */
    boolean takeMessageSlot(UUID playerId) {
        long now = clock.getAsLong();
        Long lastMessage = protectionMessageCooldowns.get(playerId);
        if (lastMessage != null && now - lastMessage < PROTECTION_MESSAGE_COOLDOWN_MS) {
            return false;
        }
        protectionMessageCooldowns.put(playerId, now);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        canPlayerModifyInChunk(event.getPlayer(), event.getBlock(), event, ProtectionRules.Action.BREAK_BLOCKS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        canPlayerModifyInChunk(event.getPlayer(), event.getBlock(), event, ProtectionRules.Action.PLACE_BLOCKS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        canPlayerModifyInChunk(event.getPlayer(), event.getBlockClicked(), event, ProtectionRules.Action.USE_BUCKETS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        canPlayerModifyInChunk(event.getPlayer(), event.getBlockClicked(), event, ProtectionRules.Action.USE_BUCKETS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        // Farmland and turtle eggs are trampled by players jumping on them (a physical action)
        if (protectFarmland && event.getAction() == Action.PHYSICAL && event.getClickedBlock() != null
                && ProtectionRules.trampleTarget(event.getClickedBlock().getType().name())) {
            canPlayerModifyInChunk(event.getPlayer(), event.getClickedBlock(), event, ProtectionRules.Action.BREAK_BLOCKS);
        }

        // Skip if not right-clicking a block
        if (event.getClickedBlock() == null)
            return;

        // Armor stands, end crystals and boats are placed by right-clicking a block, which fires no place event
        ItemStack held = event.getItem();
        if (protectEntityPlacement && event.getAction() == Action.RIGHT_CLICK_BLOCK && held != null
                && ProtectionRules.placesEntity(held.getType().name())) {
            Block placedAt = event.getClickedBlock().getRelative(event.getBlockFace());
            canPlayerModifyInChunk(event.getPlayer(), placedAt, event, ProtectionRules.Action.PLACE_BLOCKS);
            if (event.isCancelled()) {
                // The client already showed the item leaving the hand, so resend the block and the inventory
                Player player = event.getPlayer();
                hop.run(player, () -> {
                    if (player.isOnline()) {
                        notices.refreshBlock(player, placedAt);
                        notices.refreshInventory(player);
                    }
                });
                return;
            }
        }

        Block block = event.getClickedBlock();
        // Skip if the block is not interactable
        if (!Materials.interactables.contains(block.getType())) {
            return;
        }
        // Ender chests are personal storage: opening one is not a clan container access
        if (ProtectionRules.enderChestOpenAllowed(enderChestInForeignClaims, ProtectionRules.Action.INTERACT_BLOCKS,
                block.getType() == Material.ENDER_CHEST)) {
            return;
        }
        canPlayerModifyInChunk(event.getPlayer(), block, event, ProtectionRules.Action.INTERACT_BLOCKS);
        if (event.isCancelled()) {
            // Put the real block back on the client, on the player's own thread
            Player player = event.getPlayer();
            hop.run(player, () -> {
                if (player.isOnline()) {
                    notices.refreshBlock(player, block);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        // Protect certain entities (armor stands, item frames, etc.)
        Entity entity = event.getRightClicked();

        // Allow interact if target is a mob, unless it is a protected mob type
        if (entity instanceof LivingEntity && !protectsMob(entity))
            return;

        Block block = entity.getLocation().getBlock();
        canPlayerModifyInChunk(event.getPlayer(), block, event, ProtectionRules.Action.INTERACT_ENTITIES);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        // Skip if not caused by a player (directly or by a projectile)
        Player player = playerSource(event.getDamager());
        if (player == null)
            return;

        Entity target = event.getEntity();

        // Skip if target is a player (PvP is handled elsewhere)
        if (target instanceof Player)
            return;

        // Allow hit if target is a mob, unless it is a protected mob type
        if (target instanceof LivingEntity && !protectsMob(target))
            return;

        Block block = target.getLocation().getBlock();
        canPlayerModifyInChunk(player, block, event, ProtectionRules.Action.DAMAGE_ENTITIES);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (!protectVehicles)
            return;
        Player player = playerSource(event.getAttacker());
        if (player != null) {
            canPlayerModifyInChunk(player, event.getVehicle().getLocation().getBlock(), event,
                    ProtectionRules.Action.DAMAGE_ENTITIES);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!protectVehicles)
            return;
        Player player = playerSource(event.getAttacker());
        if (player != null) {
            canPlayerModifyInChunk(player, event.getVehicle().getLocation().getBlock(), event,
                    ProtectionRules.Action.DAMAGE_ENTITIES);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (!protectVehicles)
            return;
        Player player = playerSource(event.getEntered());
        if (player != null) {
            canPlayerModifyInChunk(player, event.getVehicle().getLocation().getBlock(), event,
                    ProtectionRules.Action.USE_VEHICLES);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        // A hooked armor stand or animal is pulled toward the player, which counts as damaging it
        if (event.getState() != PlayerFishEvent.State.CAUGHT_ENTITY) {
            return;
        }
        Entity caught = event.getCaught();
        if (caught == null || caught instanceof Player || !protectsMob(caught)) {
            return;
        }
        canPlayerModifyInChunk(event.getPlayer(), caught.getLocation().getBlock(), event,
                ProtectionRules.Action.DAMAGE_ENTITIES);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreakByEntity(HangingBreakByEntityEvent event) {
        if (!protectHangings)
            return;
        Block block = event.getEntity().getLocation().getBlock();
        Player player = playerSource(event.getRemover());
        if (player != null) {
            canPlayerModifyInChunk(player, block, event, ProtectionRules.Action.BREAK_BLOCKS);
        } else if (isClaimed(block)) {
            // Mobs, arrows from mobs and other non-player removers may not break claimed frames
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        // Entity-caused breaks are handled above. Explosions and physics are not.
        if (!protectHangings || event instanceof HangingBreakByEntityEvent)
            return;
        Hanging hanging = event.getEntity();
        if (isClaimed(hanging.getLocation().getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (protectHangings) {
            canPlayerModifyInChunk(event.getPlayer(), event.getBlock(), event, ProtectionRules.Action.PLACE_BLOCKS);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        // Only blocks inside claimed cells are spared; wilderness blocks still break
        event.blockList().removeIf(block -> ProtectionRules.explosionSpares(protectExplosions, ownerOf(block)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        // Beds and respawn anchors explode through this event
        event.blockList().removeIf(block -> ProtectionRules.explosionSpares(protectExplosions, ownerOf(block)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        // Extending pushes blocks in the piston's facing direction
        if (pistonBlocked(event.getBlock(), event.getDirection(), event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        // Retracting pulls blocks back toward the piston, opposite to the facing direction
        if (pistonBlocked(event.getBlock(), event.getDirection(), event.getBlocks(),
                event.getDirection().getOppositeFace())) {
            event.setCancelled(true);
        }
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
        return ProtectionRules.pistonBlocked(protectPistons, ownerOf(piston),
                ownerOf(piston.getRelative(headFace)), movedOwners, destinationOwners);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockFromTo(BlockFromToEvent event) {
        // Fluids may not flow from one owner's land into another owner's claim.
        // Flowing out of a claim into the wilderness is allowed.
        if (ProtectionRules.fluidBlocked(protectFluids, ownerOf(event.getBlock()), ownerOf(event.getToBlock()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (event.getNewState().getType() == Material.FIRE
                && ProtectionRules.claimedCellProtected(protectFire, ownerOf(event.getBlock()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (ProtectionRules.claimedCellProtected(protectFire, ownerOf(event.getBlock()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (!protectFire)
            return;
        if (event.getPlayer() != null) {
            canPlayerModifyInChunk(event.getPlayer(), event.getBlock(), event, ProtectionRules.Action.PLACE_BLOCKS);
        } else if (ProtectionRules.claimedCellProtected(true, ownerOf(event.getBlock()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block dispenser = event.getBlock();
        BlockFace facing = dispenserFacing(dispenser);
        if (facing == null)
            return;
        Block target = dispenser.getRelative(facing);
        if (ProtectionRules.transferBlocked(protectDispensers, ownerOf(dispenser), ownerOf(target))) {
            event.setCancelled(true);
        }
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

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        Block source = blockOf(event.getSource());
        Block destination = blockOf(event.getDestination());
        if (ProtectionRules.transferBlocked(protectHoppers, ownerOf(source), ownerOf(destination))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        // Players are handled in onPlayerInteract. Falling blocks are physics (sand and gravel settling), so they stay free.
        Entity entity = event.getEntity();
        if (entity instanceof Player || entity instanceof FallingBlock) {
            return;
        }
        UUID owner = ownerOf(event.getBlock());
        boolean trample = ProtectionRules.trampleTarget(event.getBlock().getType().name());
        boolean blocked = trample
                ? ProtectionRules.claimedCellProtected(protectFarmland, owner)
                : protectEntityBlockChange && ProtectionRules.blockChangingMob(entity.getType().name())
                        && ProtectionRules.claimedCellProtected(true, owner);
        if (blocked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!protectEnderPearls)
            return;
        String cause = event.getCause().name();
        if ("ENDER_PEARL".equals(cause) || "CHORUS_FRUIT".equals(cause)) {
            canPlayerModifyInChunk(event.getPlayer(), event.getTo().getBlock(), event, ProtectionRules.Action.ENTER_CLAIMS);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Seams. Production wiring lives in the Plugin* and ConfigSettings adapters at the bottom; tests
    // inject fakes through the package-private constructor.
    // ---------------------------------------------------------------------------------------------

    /** Owning clan of the cell holding a block, or null when the cell is unclaimed. Cache only. */
    interface Claims {
        UUID ownerOf(Block block);
    }

    /** An actor's cached standing. {@code clanId} and {@code toOwner} are null for a clanless member. */
    static final class Membership {
        final UUID clanId;
        final RelationType toOwner;

        Membership(UUID clanId, RelationType toOwner) {
            this.clanId = clanId;
            this.toOwner = toOwner;
        }
    }

    interface Members {
        /** Cached membership of a player relative to {@code ownerId}, or null when it is not loaded yet. */
        Membership cached(UUID playerId, UUID ownerId);

        /** Starts loading a player's membership for a later action. */
        void warm(UUID playerId);

        /**
         * Whether the owner's claims trust this player: true or false once the owner's trust list is in memory, null
         * while it is loading (the lookup then starts in the background). Default: never trusted.
         */
        default Boolean trusted(UUID playerId, UUID ownerId) {
            return Boolean.FALSE;
        }
    }

    interface Notices {
        /** Tells the player the action was denied by the clan owning the cell. */
        void denied(Player player, UUID ownerId, String reasonKey);

        /** Tells the player their clan is still loading and to try again. */
        void loading(Player player);

        /** A player was denied an action in the clan's claim; the owner's members may be alerted. Default: nothing. */
        default void raided(Player player, UUID ownerId, Block block) {
        }

        /** Re-sends the real block to the client after a cancelled interaction. */
        void refreshBlock(Player player, Block block);

        /** Resends the player's inventory after a cancelled item use, so a denied item is not shown as gone. */
        void refreshInventory(Player player);
    }

    /** Runs a task on the player's own thread (Folia region or main thread). */
    interface Hop {
        void run(Player player, Runnable task);
    }

    /** Protection toggles from claim-flags.yml and protection.yml. */
    interface Settings {
        /** The {@code protections.<key>} toggle in claim-flags.yml; true when unset. */
        boolean flag(String key);

        ProtectionRules.Grants grants();

        boolean enderChestInForeignClaims();

        /** Capabilities that per-player trust covers, from trust.yml. Default: none. */
        default EnumSet<ProtectionRules.Capability> trustActions() {
            return EnumSet.noneOf(ProtectionRules.Capability.class);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Production adapters
    // ---------------------------------------------------------------------------------------------

    private static final class PluginClaims implements Claims {
        private final MineClans plugin;

        PluginClaims(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public UUID ownerOf(Block block) {
            ChunkCoordinate chunk = plugin.getClaimedChunks().getChunkAt(block);
            return chunk == null ? null : chunk.getFactionId();
        }
    }

    private static final class PluginMembers implements Members {
        private final MineClans plugin;

        PluginMembers(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public Membership cached(UUID playerId, UUID ownerId) {
            FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(playerId);
            if (member == null) {
                return null;
            }
            Faction clan = member.getFaction();
            return clan == null ? new Membership(null, null)
                    : new Membership(clan.getId(), clan.getRelationType(ownerId));
        }

        @Override
        public void warm(UUID playerId) {
            plugin.getFactionPlayerManager().preloadPlayerAsync(playerId);
        }

        /**
         * Trust for this owner's claims. Enemies are declared one way at a time, so an enemy is any clan that either
         * side has marked ENEMY (the same rule the add path uses). Trust is refused when the owner has declared the
         * actor's clan an enemy, even if the actor's clan has not returned the declaration. When the owner's clan is
         * not in memory yet, the answer is still loading (null), never a guess.
         */
        @Override
        public Boolean trusted(UUID playerId, UUID ownerId) {
            com.arkflame.mineclans.features.ClaimTrustFeature trust = plugin.getClaimTrust();
            if (trust == null) {
                return Boolean.FALSE;
            }
            FactionPlayer actor = plugin.getFactionPlayerManager().getIfCached(playerId);
            Faction actorClan = actor == null ? null : actor.getFaction();
            boolean ownerDeclaresActorEnemy = false;
            if (actorClan != null) {
                Faction owner = plugin.getFactionManager().getFactionIfCached(ownerId);
                if (owner == null) {
                    plugin.getFactionManager().preloadFactionAsync(ownerId);
                    return null;
                }
                ownerDeclaresActorEnemy = owner.getRelationType(actorClan.getId()) == RelationType.ENEMY;
            }
            return ClaimTrustRules.trustAnswer(ownerDeclaresActorEnemy, trust.cachedTrust(playerId, ownerId));
        }
    }

    private static final class PluginNotices implements Notices {
        private final MineClans plugin;

        PluginNotices(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public void denied(Player player, UUID ownerId, String reasonKey) {
            Faction faction = plugin.getFactionManager().getFactionIfCached(ownerId);
            if (faction == null) {
                plugin.getFactionManager().preloadFactionAsync(ownerId);
            }
            ConfigWrapper messages = plugin.getMessages(player);
            String factionName = faction != null ? faction.getName() : messages.getText("factions.unknown_clan");
            ChatColors.sendMessage(player, messages.getText("factions.protection_denied",
                    "%action%", messages.getText(reasonKey), "%faction%", factionName));
        }

        @Override
        public void loading(Player player) {
            ChatColors.sendMessage(player, plugin.getMessages(player).getText("factions.membership_loading"));
        }

        @Override
        public void raided(Player player, UUID ownerId, Block block) {
            com.arkflame.mineclans.features.ClaimAlertFeature alerts = plugin.getClaimAlerts();
            if (alerts != null && block != null) {
                alerts.raid(player, ownerId, block.getX(), block.getZ());
            }
        }

        @Override
        public void refreshBlock(Player player, Block block) {
            plugin.getProtocolLibHook().sendBlockChange(player, block);
        }

        @Override
        public void refreshInventory(Player player) {
            // Present on every supported version, 1.8 through 26.x
            player.updateInventory();
        }
    }

    private static final class ConfigSettings implements Settings {
        private final MineClans plugin;

        ConfigSettings(MineClans plugin) {
            this.plugin = plugin;
        }

        @Override
        public boolean flag(String key) {
            ConfigService configs = plugin.getConfigService();
            return configs == null || configs.getBoolean("claim-flags", "protections." + key, true);
        }

        /** Every ally and truce switch in protection.yml; all false when the file is off or missing. */
        @Override
        public ProtectionRules.Grants grants() {
            ConfigService configs = plugin.getConfigService();
            if (configs == null || !configs.isEnabled("protection")) {
                return ProtectionRules.Grants.NONE;
            }
            ProtectionRules.Grants.Builder builder = ProtectionRules.Grants.builder();
            for (ProtectionRules.Relation relation : new ProtectionRules.Relation[] {
                    ProtectionRules.Relation.ALLY, ProtectionRules.Relation.TRUCE}) {
                for (ProtectionRules.Capability capability : ProtectionRules.Capability.values()) {
                    builder.grant(relation, capability,
                            configs.getBoolean("protection", ProtectionRules.configPath(relation, capability), false));
                }
            }
            return builder.build();
        }

        /** Actions from trust.yml's {@code actions} list; empty when the trust feature is off or unreadable. */
        @Override
        public EnumSet<ProtectionRules.Capability> trustActions() {
            ConfigService configs = plugin.getConfigService();
            if (configs == null || !configs.isEnabled("trust")) {
                return EnumSet.noneOf(ProtectionRules.Capability.class);
            }
            return ProtectionRules.trustActions(configs.getStringList("trust", "actions"));
        }

        /** The ender chest switch lives in protection.yml and is off when that file is disabled or missing. */
        @Override
        public boolean enderChestInForeignClaims() {
            ConfigService configs = plugin.getConfigService();
            return configs != null && configs.isEnabled("protection")
                    && configs.getBoolean("protection", "ender-chest-in-foreign-claims", true);
        }
    }
}
