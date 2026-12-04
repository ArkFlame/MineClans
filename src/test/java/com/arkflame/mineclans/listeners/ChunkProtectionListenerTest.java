package com.arkflame.mineclans.listeners;

import static com.arkflame.mineclans.listeners.BukkitFakes.block;
import static com.arkflame.mineclans.listeners.BukkitFakes.entity;
import static com.arkflame.mineclans.listeners.BukkitFakes.location;
import static com.arkflame.mineclans.listeners.BukkitFakes.player;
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
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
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
        return new PlayerInteractEvent(actor(), Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.NORTH);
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
}
