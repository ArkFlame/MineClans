package com.arkflame.mineclans.listeners;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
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
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.utils.Materials;

/**
 * Handles protection of claimed chunks for Factions.
 *
 * Player actions are checked against the actor's clan (enemies and clanless
 * players are blocked). Non-player actions such as pistons, fluids, fire,
 * dispensers and hoppers are checked by ownership: they may not move or change
 * a block between two different owners. Each server-wide rule has a toggle under
 * {@code protections} in claim-flags.yml. Lookups use the cached claim map only.
 */
public class ChunkProtectionListener implements Listener {

    private final MineClans plugin;
    private final ClaimedChunks claimedChunks;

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

    public ChunkProtectionListener(MineClans plugin) {
        this.plugin = plugin;
        this.claimedChunks = plugin.getClaimedChunks();
        reloadSettings();
    }

    /** Re-reads the {@code protections} toggles from claim-flags.yml. Safe to call from any thread. */
    public void reloadSettings() {
        ConfigService configs = plugin.getConfigService();
        this.protectExplosions = protection(configs, "explosions");
        this.protectPistons = protection(configs, "pistons");
        this.protectFluids = protection(configs, "fluids");
        this.protectFire = protection(configs, "fire");
        this.protectHoppers = protection(configs, "hoppers");
        this.protectDispensers = protection(configs, "dispensers");
        this.protectHangings = protection(configs, "hangings");
        this.protectAnimals = protection(configs, "animals");
        this.protectArmorStands = protection(configs, "armor-stands");
        this.protectVehicles = protection(configs, "vehicles");
        this.protectFarmland = protection(configs, "farmland");
        this.protectEnderPearls = protection(configs, "ender-pearls");
    }

    private static boolean protection(ConfigService configs, String key) {
        return configs == null || configs.getBoolean("claim-flags", "protections." + key, true);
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

        // Only the owning clan's members stand as OWN; every other clan and clanless players are denied
        UUID playerFactionId = getPlayerFactionId(player.getUniqueId());
        ProtectionRules.Relation relation = ProtectionRules.relationOf(claimingFactionId, playerFactionId, null);
        if (ProtectionRules.playerMayAct(relation, false)) {
            return true;
        }

        // Otherwise, cancel the event and notify the player
        if (event != null) {
            event.setCancelled(true);
            sendProtectionMessage(player, claimingFactionId, ProtectionRules.reasonKey(action));
        }
        return false;
    }

    /** Owning faction of the chunk holding the block, or null when unclaimed. Cache only. */
    private UUID ownerOf(Block block) {
        if (block == null) {
            return null;
        }
        ChunkCoordinate chunk = claimedChunks.getChunkAt(block);
        return chunk == null ? null : chunk.getFactionId();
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

    /**
     * Gets a player's faction ID
     *
     * @param playerId The player's UUID
     * @return The faction ID or null if not in a faction
     */
    private UUID getPlayerFactionId(UUID playerId) {
        FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(playerId);
        if (member == null) {
            plugin.getFactionPlayerManager().preloadPlayerAsync(playerId);
            return null;
        }
        Faction faction = member.getFaction();
        if (faction == null)
            return null;
        return faction.getId();
    }

    /**
     * Sends a protection message to a player with cooldown
     *
     * @param player     The player to notify
     * @param factionId  The ID of the faction that owns the chunk
     * @param actionType The type of action that was blocked
     */
    private void sendProtectionMessage(Player player, UUID factionId, String actionType) {
        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();

        // Check cooldown
        Long lastMessage = protectionMessageCooldowns.get(playerId);
        if (lastMessage != null && now - lastMessage < PROTECTION_MESSAGE_COOLDOWN_MS) {
            return; // Still in cooldown
        }

        // Update cooldown
        protectionMessageCooldowns.put(playerId, now);

        // Send message
        Faction faction = plugin.getFactionManager().getFactionIfCached(factionId);
        if (faction == null) {
            plugin.getFactionManager().preloadFactionAsync(factionId);
        }
        ConfigWrapper messages = plugin.getMessages(player);
        String factionName = faction != null ? faction.getName() : messages.getText("factions.unknown_clan");
        ChatColors.sendMessage(player, messages.getText("factions.protection_denied",
                "%action%", messages.getText(actionType), "%faction%", factionName));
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
        // Farmland is trampled by players jumping on it (a physical action)
        if (protectFarmland && event.getAction() == Action.PHYSICAL && event.getClickedBlock() != null
                && event.getClickedBlock().getType() == Material.FARMLAND) {
            canPlayerModifyInChunk(event.getPlayer(), event.getClickedBlock(), event, ProtectionRules.Action.BREAK_BLOCKS);
        }

        // Skip if not right-clicking a block
        if (event.getClickedBlock() == null)
            return;

        Block block = event.getClickedBlock();
        // Skip if the block is not interactable
        if (!Materials.interactables.contains(block.getType())) {
            return;
        }
        canPlayerModifyInChunk(event.getPlayer(), block, event, ProtectionRules.Action.INTERACT_BLOCKS);
        if (block != null && event.isCancelled()) {
            MineClans.runForEntity(event.getPlayer(), () -> {
                if (event.getPlayer().isOnline()) {
                    MineClans.getInstance().getProtocolLibHook().sendBlockChange(event.getPlayer(), block);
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
        if (pistonBlocked(event.getBlock(), event.getDirection(), event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (pistonBlocked(event.getBlock(), event.getDirection(), event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    /** True when the piston, its head cell or any moved block crosses into a cell owned by another clan. */
    private boolean pistonBlocked(Block piston, BlockFace direction, List<Block> moved) {
        List<UUID> movedOwners = new ArrayList<>(moved.size());
        List<UUID> destinationOwners = new ArrayList<>(moved.size());
        for (Block block : moved) {
            movedOwners.add(ownerOf(block));
            destinationOwners.add(ownerOf(block.getRelative(direction)));
        }
        return ProtectionRules.pistonBlocked(protectPistons, ownerOf(piston),
                ownerOf(piston.getRelative(direction)), movedOwners, destinationOwners);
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
        if (!(dispenser.getBlockData() instanceof Directional))
            return;
        Block target = dispenser.getRelative(((Directional) dispenser.getBlockData()).getFacing());
        if (ProtectionRules.transferBlocked(protectDispensers, ownerOf(dispenser), ownerOf(target))) {
            event.setCancelled(true);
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
        // Mobs and projectiles trampling farmland (players are handled in onPlayerInteract)
        if (!(event.getEntity() instanceof Player) && event.getBlock().getType() == Material.FARMLAND
                && ProtectionRules.claimedCellProtected(protectFarmland, ownerOf(event.getBlock()))) {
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
}
