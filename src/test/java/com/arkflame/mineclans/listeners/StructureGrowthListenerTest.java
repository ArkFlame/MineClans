package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.event.world.StructureGrowEvent;
import org.junit.Test;

/**
 * Tree and mushroom growth crossing into a claim it does not belong to. The owner lookup is keyed by x: x 0 is
 * wilderness, x 1 is clan A's claim and x 2 is clan B's claim.
 */
public class StructureGrowthListenerTest {

    private static final UUID CLAN_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID CLAN_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static UUID ownerByX(Block block) {
        switch (block.getX()) {
            case 1:
                return CLAN_A;
            case 2:
                return CLAN_B;
            default:
                return null;
        }
    }

    private static Location originAt(int x) {
        return BukkitFakes.location(BukkitFakes.world(), x, 64, 0);
    }

    private static BlockState stateAt(int x) {
        Block block = BukkitFakes.block(x, 64, 0, Material.AIR);
        return BukkitFakes.proxy(BlockState.class, (proxy, method, args) -> "getBlock".equals(method.getName())
                ? block
                : BukkitFakes.objectMethod(proxy, method, args, "state@" + x));
    }

    private static StructureGrowEvent growth(int originX, int... blockXs) {
        List<BlockState> blocks = new ArrayList<>();
        for (int x : blockXs) {
            blocks.add(stateAt(x));
        }
        return new StructureGrowEvent(originAt(originX), TreeType.TREE, false, null, blocks);
    }

    private static StructureGrowthListener listener(boolean enabled) {
        return new StructureGrowthListener(StructureGrowthListenerTest::ownerByX, () -> enabled);
    }

    @Test
    public void wildernessTreeCannotGrowIntoAClaimButKeepsItsOwnBlocks() {
        StructureGrowEvent event = growth(0, 1, 0);

        listener(true).onStructureGrow(event);

        assertFalse(event.isCancelled());
        assertEquals(1, event.getBlocks().size());
        assertEquals(0, event.getBlocks().get(0).getX());
    }

    @Test
    public void treeWhollyInsideOtherClansClaimIsCancelled() {
        StructureGrowEvent event = growth(0, 1, 2);

        listener(true).onStructureGrow(event);

        assertTrue(event.isCancelled());
        assertTrue(event.getBlocks().isEmpty());
    }

    @Test
    public void clanTreeGrowingInsideItsOwnClaimIsUntouched() {
        StructureGrowEvent event = growth(1, 1, 1);

        listener(true).onStructureGrow(event);

        assertFalse(event.isCancelled());
        assertEquals(2, event.getBlocks().size());
    }

    @Test
    public void claimTreeGrowingOutIntoWildernessIsAllowed() {
        StructureGrowEvent event = growth(1, 0, 0);

        listener(true).onStructureGrow(event);

        assertFalse(event.isCancelled());
        assertEquals(2, event.getBlocks().size());
    }

    @Test
    public void clanTreeCannotGrowIntoAnotherClansClaim() {
        StructureGrowEvent event = growth(1, 2);

        listener(true).onStructureGrow(event);

        assertTrue(event.isCancelled());
    }

    @Test
    public void switchOffLeavesEveryGrowthAlone() {
        StructureGrowEvent event = growth(0, 1, 2);

        listener(false).onStructureGrow(event);

        assertFalse(event.isCancelled());
        assertEquals(2, event.getBlocks().size());
    }
}
